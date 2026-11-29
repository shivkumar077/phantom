package io.phantom.controlplane.domain.identity;

import io.phantom.controlplane.domain.DomainProvisioningService;
import io.phantom.controlplane.domain.tenant.Tenant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class HumanIdentityPostgresIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired private DomainProvisioningService provisioningService;
    @Autowired private PhantomUserRepository userRepository;
    @Autowired private ExternalIdentityRepository externalIdentityRepository;
    @Autowired private RbacRoleRepository roleRepository;
    @Autowired private TenantMembershipRepository membershipRepository;
    @Autowired private HumanIdentityService identityService;
    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    void persistsV11IdentityRbacSchemaAndEnforcesImmutableRbacAuditTrigger() {
        Tenant tenant = provisioningService.createTenant("Identity Corp", "identity-corp");
        PhantomUser user = userRepository.save(new PhantomUser(
                UUID.randomUUID(), "Jane Admin", "jane@identity.io", true));
        externalIdentityRepository.save(new ExternalIdentity(
                UUID.randomUUID(), user, "https://idp.identity.io", "sub-jane"));

        RbacRole ownerRole = roleRepository.findByName("TENANT_OWNER").orElseThrow();
        TenantMembership membership = membershipRepository.save(new TenantMembership(
                UUID.randomUUID(), tenant, user, MembershipStatus.ACTIVE, Set.of(ownerRole)));

        Jwt jwt = Jwt.withTokenValue("tok")
                .header("alg", "RS256")
                .issuer("https://idp.identity.io")
                .subject("sub-jane")
                .build();
        HumanPrincipal principal = identityService.authorizeTenantAction(
                new JwtAuthenticationToken(jwt, java.util.List.of()), tenant.getId(), "role.manage", "membership:" + membership.getId());
        assertThat(principal.userId()).isEqualTo(user.getId());
        assertThat(principal.permissions()).contains("role.manage", "experiment.approve");

        // V11 trigger blocks UPDATE/DELETE on rbac_audit_events
        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE rbac_audit_events SET outcome = 'TAMPERED' WHERE tenant_id = ?", tenant.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbcTemplate.update(
                "DELETE FROM rbac_audit_events WHERE tenant_id = ?", tenant.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
