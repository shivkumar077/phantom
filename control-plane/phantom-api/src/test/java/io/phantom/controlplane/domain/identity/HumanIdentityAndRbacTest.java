package io.phantom.controlplane.domain.identity;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HumanIdentityAndRbacTest {

    @Mock private ExternalIdentityRepository externalIdentityRepository;
    @Mock private TenantMembershipRepository membershipRepository;
    @Mock private RbacRoleRepository roleRepository;
    @Mock private RbacAuditEventRepository auditEventRepository;

    @Test
    void jwtDecoderValidatesSignatureIssuerAudienceExpirationAndFailsClosedWhenUnconfigured() throws Exception {
        SecurityConfiguration config = new SecurityConfiguration();

        // 1. Fail-closed when OIDC is unconfigured
        JwtDecoder unconfigured = config.jwtDecoder(new OidcSecurityProperties(null, null, List.of("phantom-api")));
        assertThatThrownBy(() -> unconfigured.decode("any.token.here"))
                .isInstanceOf(JwtException.class)
                .hasMessageContaining("fail-closed");

        // 2. Real RSA keypair + local JWKS endpoint
        RSAKey signingKey = new RSAKeyGenerator(2048).keyID("kid-1").generate();
        RSAKey otherKey = new RSAKeyGenerator(2048).keyID("kid-1").generate();
        byte[] jwksBytes = new JWKSet(signingKey.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);

        HttpServer jwksServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        jwksServer.createContext("/jwks.json", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, jwksBytes.length);
            exchange.getResponseBody().write(jwksBytes);
            exchange.close();
        });
        jwksServer.start();
        try {
            String issuer = "https://idp.phantom.test";
            String jwksUri = "http://127.0.0.1:" + jwksServer.getAddress().getPort() + "/jwks.json";
            JwtDecoder decoder = config.jwtDecoder(
                    new OidcSecurityProperties(issuer, jwksUri, List.of("phantom-api")));

            // Valid JWT
            String validToken = signJwt(signingKey, issuer, "sub-123", List.of("phantom-api"),
                    Instant.now().plusSeconds(300));
            Jwt decoded = decoder.decode(validToken);
            assertThat(decoded.getSubject()).isEqualTo("sub-123");
            assertThat(decoded.getIssuer().toString()).isEqualTo(issuer);

            // Wrong signature
            String wrongSig = signJwt(otherKey, issuer, "sub-123", List.of("phantom-api"),
                    Instant.now().plusSeconds(300));
            assertThatThrownBy(() -> decoder.decode(wrongSig))
                    .isInstanceOf(JwtException.class);

            // Wrong issuer
            String wrongIssuer = signJwt(signingKey, "https://evil.test", "sub-123", List.of("phantom-api"),
                    Instant.now().plusSeconds(300));
            assertThatThrownBy(() -> decoder.decode(wrongIssuer))
                    .isInstanceOf(JwtException.class);

            // Wrong audience
            String wrongAud = signJwt(signingKey, issuer, "sub-123", List.of("other-api"),
                    Instant.now().plusSeconds(300));
            assertThatThrownBy(() -> decoder.decode(wrongAud))
                    .isInstanceOf(JwtException.class);

            // Expired JWT
            String expired = signJwt(signingKey, issuer, "sub-123", List.of("phantom-api"),
                    Instant.now().minusSeconds(600));
            assertThatThrownBy(() -> decoder.decode(expired))
                    .isInstanceOf(JwtException.class);
        } finally {
            jwksServer.stop(0);
        }
    }

    @Test
    void enforcesIssuerSubjectMappingUserStatusMembershipStatusCrossTenantAndPermissions() {
        HumanIdentityService service = new HumanIdentityService(
                externalIdentityRepository, membershipRepository, roleRepository, auditEventRepository);

        Tenant tenantA = new Tenant(UUID.randomUUID(), "Acme", "acme", TenantStatus.ACTIVE);
        Tenant tenantB = new Tenant(UUID.randomUUID(), "Globex", "globex", TenantStatus.ACTIVE);
        PhantomUser alice = new PhantomUser(UUID.randomUUID(), "Alice", "alice@acme.io", true);
        ExternalIdentity aliceExt = new ExternalIdentity(
                UUID.randomUUID(), alice, "https://idp.example", "sub-alice");

        Jwt aliceJwt = Jwt.withTokenValue("tok")
                .header("alg", "RS256")
                .issuer("https://idp.example")
                .subject("sub-alice")
                .claim("email", "alice@acme.io")
                .build();
        JwtAuthenticationToken aliceAuth = new JwtAuthenticationToken(aliceJwt, List.of());

        // Non-JWT authentication (e.g. connector/username) cannot impersonate a human user
        assertThatThrownBy(() -> service.resolveAuthenticatedUser(
                new UsernamePasswordAuthenticationToken("connector-1", "secret")))
                .isInstanceOf(InsufficientAuthenticationException.class);

        // Unknown (issuer, subject) rejected even with matching email claim
        when(externalIdentityRepository.findByIssuerAndSubject("https://idp.example", "sub-alice"))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.resolveAuthenticatedUser(aliceAuth))
                .isInstanceOf(AccessDeniedException.class);

        // Inactive user rejected
        alice.deactivate();
        when(externalIdentityRepository.findByIssuerAndSubject("https://idp.example", "sub-alice"))
                .thenReturn(Optional.of(aliceExt));
        assertThatThrownBy(() -> service.resolveAuthenticatedUser(aliceAuth))
                .isInstanceOf(AccessDeniedException.class);

        // Active user + suspended membership rejected
        alice.activate();
        RbacPermission readPerm = new RbacPermission(UUID.randomUUID(), "experiment.read", "Read experiments");
        RbacPermission createPerm = new RbacPermission(UUID.randomUUID(), "experiment.create", "Create experiments");
        RbacPermission roleManagePerm = new RbacPermission(UUID.randomUUID(), "role.manage", "Manage roles");
        RbacRole viewerRole = new RbacRole(UUID.randomUUID(), "VIEWER", "Viewer", true, Set.of(readPerm));
        RbacRole adminRole = new RbacRole(UUID.randomUUID(), "TENANT_ADMIN", "Admin", true,
                Set.of(readPerm, createPerm, roleManagePerm));

        TenantMembership membershipA = new TenantMembership(
                UUID.randomUUID(), tenantA, alice, MembershipStatus.SUSPENDED, Set.of(viewerRole));
        when(membershipRepository.findByTenantIdAndUserId(tenantA.getId(), alice.getId()))
                .thenReturn(Optional.of(membershipA));
        assertThatThrownBy(() -> service.authorizeTenantAction(
                aliceAuth, tenantA.getId(), "experiment.read", "experiment:1"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("ACTIVE membership");

        // Cross-tenant access denied
        when(membershipRepository.findByTenantIdAndUserId(tenantB.getId(), alice.getId()))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.authorizeTenantAction(
                aliceAuth, tenantB.getId(), "experiment.read", "experiment:1"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("ACTIVE membership");

        // Active VIEWER allowed experiment.read, denied experiment.create
        membershipA.updateStatus(MembershipStatus.ACTIVE);
        HumanPrincipal principal = service.authorizeTenantAction(
                aliceAuth, tenantA.getId(), "experiment.read", "experiment:1");
        assertThat(principal.userId()).isEqualTo(alice.getId());
        assertThat(principal.hasPermission("experiment.read")).isTrue();

        assertThatThrownBy(() -> service.authorizeTenantAction(
                aliceAuth, tenantA.getId(), "experiment.create", "experiment:1"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("experiment.create");
        verify(auditEventRepository, atLeastOnce()).save(any(RbacAuditEvent.class));

        // Role assignment updates permissions and records audit event
        membershipA.replaceRoles(Set.of(adminRole));
        when(membershipRepository.findById(membershipA.getId()))
                .thenReturn(Optional.of(membershipA));
        when(roleRepository.findByName("VIEWER")).thenReturn(Optional.of(viewerRole));
        when(membershipRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        TenantMembership updated = service.assignRoles(
                aliceAuth, tenantA.getId(), membershipA.getId(), Set.of("VIEWER"));
        assertThat(updated.getRoles()).extracting(RbacRole::getName).containsExactly("VIEWER");
    }

    private static String signJwt(
            RSAKey key,
            String issuer,
            String subject,
            List<String> audience,
            Instant expiresAt
    ) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .subject(subject)
                .audience(audience)
                .issueTime(Date.from(Instant.now().minusSeconds(10)))
                .expirationTime(Date.from(expiresAt))
                .build();
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256)
                .type(JOSEObjectType.JWT)
                .keyID(key.getKeyID())
                .build();
        SignedJWT jwt = new SignedJWT(header, claims);
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }
}
