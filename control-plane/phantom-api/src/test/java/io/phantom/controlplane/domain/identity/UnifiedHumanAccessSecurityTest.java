package io.phantom.controlplane.domain.identity;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import io.phantom.controlplane.domain.connector.Connector;
import io.phantom.controlplane.domain.connector.ConnectorRepository;
import io.phantom.controlplane.domain.connector.ConnectorStatus;
import io.phantom.controlplane.domain.environment.EnvironmentStatus;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.CreateExperimentRequest;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.ExperimentResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceController;
import io.phantom.controlplane.domain.governance.ChaosGovernanceService;
import io.phantom.controlplane.domain.governance.ExperimentLifecycleState;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import io.phantom.controlplane.domain.topology.BlastRadiusAnalysisService;
import io.phantom.controlplane.domain.topology.CriticalityLevel;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.AnalysisDirection;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.BlastRadiusRequest;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.BlastRadiusResponse;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.ComponentSummary;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.SeverityLabel;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.TopologyQualitySummary;
import io.phantom.controlplane.domain.topology.DependencyIntelligenceController;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinController;
import io.phantom.controlplane.domain.topology.DigitalTwinService;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.CreateScenarioRequest;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.ScenarioResponse;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationController;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationService;
import io.phantom.controlplane.domain.topology.ScenarioFailureType;
import io.phantom.controlplane.domain.topology.TopologyLifecycleStatus;
import io.phantom.controlplane.domain.topology.TopologyReconciliationService;
import io.phantom.controlplane.health.HealthController;
import io.phantom.controlplane.health.HealthResponse;
import io.phantom.controlplane.health.HealthService;
import io.phantom.controlplane.integrations.pcp.security.ConnectorAuthenticationService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end Spring Security filter-chain + service authorization tests for M9.4:
 * real RS256 OIDC JWT validation, RBAC permissions, tenant/membership isolation,
 * mTLS connector compatibility, channel separation, and deny-by-default fallback.
 */
@WebMvcTest({
        DigitalTwinController.class,
        DependencyIntelligenceController.class,
        ReliabilitySimulationController.class,
        ChaosGovernanceController.class,
        IdentityRbacController.class,
        HealthController.class
})
@Import({
        SecurityConfiguration.class,
        DigitalTwinAuthorizationService.class,
        HumanIdentityService.class,
        UnifiedHumanAccessSecurityTest.OidcTestConfig.class
})
class UnifiedHumanAccessSecurityTest {

    private static final String ISSUER = "https://idp.phantom.test";
    private static final String AUDIENCE = "phantom-api";

    private static RSAKey signingKey;
    private static RSAKey rogueKey;
    private static HttpServer jwksServer;

    @TestConfiguration
    static class OidcTestConfig {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() throws Exception {
            signingKey = new RSAKeyGenerator(2048).keyID("kid-1").generate();
            rogueKey = new RSAKeyGenerator(2048).keyID("kid-1").generate();
            byte[] jwksBytes = new JWKSet(signingKey.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);

            jwksServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            jwksServer.createContext("/jwks.json", exchange -> {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, jwksBytes.length);
                exchange.getResponseBody().write(jwksBytes);
                exchange.close();
            });
            jwksServer.start();

            String jwksUri = "http://127.0.0.1:" + jwksServer.getAddress().getPort() + "/jwks.json";
            return new SecurityConfiguration().jwtDecoder(
                    new OidcSecurityProperties(ISSUER, jwksUri, List.of(AUDIENCE)));
        }
    }

    @AfterAll
    static void stopServer() {
        if (jwksServer != null) {
            jwksServer.stop(0);
        }
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @MockitoBean private ExternalIdentityRepository externalIdentityRepository;
    @MockitoBean private TenantMembershipRepository membershipRepository;
    @MockitoBean private RbacRoleRepository roleRepository;
    @MockitoBean private RbacAuditEventRepository auditEventRepository;
    @MockitoBean private ConnectorRepository connectorRepository;

    @MockitoBean private DigitalTwinService digitalTwinService;
    @MockitoBean private TopologyReconciliationService reconciliationService;
    @MockitoBean private BlastRadiusAnalysisService analysisService;
    @MockitoBean private ReliabilitySimulationService simulationService;
    @MockitoBean private ChaosGovernanceService governanceService;
    @MockitoBean private HealthService healthService;

    @Test
    void enforcesUnifiedHumanAccessRbacBoundariesAndConnectorCompatibility() throws Exception {
        UUID tenantAId = UUID.randomUUID();
        UUID tenantBId = UUID.randomUUID();
        UUID envAId = UUID.randomUUID();
        UUID envBId = UUID.randomUUID();
        UUID topologyId = UUID.randomUUID();
        UUID nodeId = UUID.randomUUID();

        Tenant tenantA = new Tenant(tenantAId, "Acme", "acme", TenantStatus.ACTIVE);
        Project projectA = new Project(UUID.randomUUID(), tenantA, "Core", "core", null);
        ExecutionEnvironment envA = new ExecutionEnvironment(
                envAId, tenantA, projectA, "staging", EnvironmentType.STAGING, EnvironmentStatus.ACTIVE);

        PhantomUser engineer = new PhantomUser(UUID.randomUUID(), "Alice Eng", "alice@acme.io", true);
        ExternalIdentity engExt = new ExternalIdentity(UUID.randomUUID(), engineer, ISSUER, "sub-alice");

        RbacPermission topoRead = new RbacPermission(UUID.randomUUID(), "topology.read", "Read");
        RbacPermission topoManage = new RbacPermission(UUID.randomUUID(), "topology.manage", "Manage");
        RbacPermission simCreate = new RbacPermission(UUID.randomUUID(), "simulation.create", "Simulate");
        RbacPermission expCreate = new RbacPermission(UUID.randomUUID(), "experiment.create", "Create exp");
        RbacRole platformRole = new RbacRole(UUID.randomUUID(), "PLATFORM_ENGINEER", "Platform", true,
                Set.of(topoRead, topoManage, simCreate, expCreate));
        RbacRole viewerRole = new RbacRole(UUID.randomUUID(), "VIEWER", "Viewer", true, Set.of(topoRead));

        TenantMembership activeMembership = new TenantMembership(
                UUID.randomUUID(), tenantA, engineer, MembershipStatus.ACTIVE, Set.of(platformRole));

        when(externalIdentityRepository.findByIssuerAndSubject(ISSUER, "sub-alice"))
                .thenReturn(Optional.of(engExt));
        when(membershipRepository.findByTenantIdAndUserId(tenantAId, engineer.getId()))
                .thenReturn(Optional.of(activeMembership));
        when(membershipRepository.findByTenantIdAndUserId(tenantBId, engineer.getId()))
                .thenReturn(Optional.empty());

        String validJwt = signJwt(signingKey, ISSUER, "sub-alice", List.of(AUDIENCE), Instant.now().plusSeconds(300));
        String expiredJwt = signJwt(signingKey, ISSUER, "sub-alice", List.of(AUDIENCE), Instant.now().minusSeconds(600));
        String wrongSigJwt = signJwt(rogueKey, ISSUER, "sub-alice", List.of(AUDIENCE), Instant.now().plusSeconds(300));

        // 1. Public health endpoint remains accessible without auth
        when(healthService.getHealth()).thenReturn(new HealthResponse("phantom-api", "UP", Instant.now()));
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk());

        // 2. Unmapped /api/v1/** endpoint is denied by fallback filter chain
        mockMvc.perform(get("/api/v1/unmapped-secret-route")
                        .header("Authorization", "Bearer " + validJwt))
                .andExpect(status().isForbidden());

        // 3. Invalid / expired JWT rejected with 401 on Digital Twin & Governance routes
        mockMvc.perform(get("/api/v1/topologies/{id}", topologyId)
                        .header("Authorization", "Bearer " + expiredJwt)
                        .header(DigitalTwinController.TENANT_HEADER, tenantAId.toString()))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/topologies/{id}", topologyId)
                        .header("Authorization", "Bearer " + wrongSigJwt)
                        .header(DigitalTwinController.TENANT_HEADER, tenantAId.toString()))
                .andExpect(status().isUnauthorized());

        // 4. Human JWT access to Digital Twin, Dependency Analysis, Simulations, and Governance
        when(digitalTwinService.getTopology(any(), eq(topologyId)))
                .thenReturn(new TopologyResponse(
                        topologyId, tenantAId, projectA.getId(), envAId, "prod-graph",
                        null, TopologyLifecycleStatus.ACTIVE, 1L, Instant.now(), Instant.now()));
        mockMvc.perform(get("/api/v1/topologies/{id}", topologyId)
                        .header("Authorization", "Bearer " + validJwt)
                        .header(DigitalTwinController.TENANT_HEADER, tenantAId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("prod-graph"));

        when(analysisService.analyzeBlastRadius(any(), eq(topologyId), any()))
                .thenReturn(new BlastRadiusResponse(
                        topologyId,
                        new ComponentSummary(nodeId, "k8s://pod-1", "checkout", null, CriticalityLevel.HIGH, null),
                        null, 1, 2, false, null,
                        new TopologyQualitySummary(1L, UUID.randomUUID(), 1L, false, 0, 0, 0),
                        List.of(), List.of(), List.of(), Instant.now()));
        mockMvc.perform(post("/api/v1/topologies/{id}/analysis/blast-radius", topologyId)
                        .header("Authorization", "Bearer " + validJwt)
                        .header(DigitalTwinController.TENANT_HEADER, tenantAId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BlastRadiusRequest(nodeId, AnalysisDirection.DOWNSTREAM, 2, 100, null, false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.target.displayName").value("checkout"));

        when(simulationService.createScenario(any(), eq(topologyId), any()))
                .thenAnswer(inv -> {
                    AuthorizedTenantContext ctx = inv.getArgument(0);
                    return new ScenarioResponse(
                            UUID.randomUUID(), tenantAId, envAId, topologyId, "az-loss", null,
                            ScenarioFailureType.POD_FAILURE, nodeId, Map.of(),
                            CriticalityLevel.HIGH, 1L, true, ctx.actorIdentity(), Instant.now(), Instant.now());
                });
        mockMvc.perform(post("/api/v1/topologies/{id}/scenarios", topologyId)
                        .header("Authorization", "Bearer " + validJwt)
                        .header(DigitalTwinController.TENANT_HEADER, tenantAId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateScenarioRequest(
                                "az-loss", null, ScenarioFailureType.POD_FAILURE,
                                nodeId, Map.of(), CriticalityLevel.HIGH, true))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdBy").value("user:" + engineer.getId()));

        when(governanceService.createExperiment(any(), eq(topologyId), any()))
                .thenReturn(new ExperimentResponse(
                        UUID.randomUUID(), tenantAId, envAId, topologyId, UUID.randomUUID(), nodeId,
                        null, "pod-fail", ScenarioFailureType.POD_FAILURE, 60, 5, CriticalityLevel.MEDIUM,
                        BigDecimal.ZERO, "user:" + engineer.getId(), 1L, ExperimentLifecycleState.PROPOSED,
                        List.of(), Instant.now(), Instant.now()));
        mockMvc.perform(post("/api/v1/topologies/{id}/experiments", topologyId)
                        .header("Authorization", "Bearer " + validJwt)
                        .header(DigitalTwinController.TENANT_HEADER, tenantAId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateExperimentRequest(
                                "pod-fail", null, UUID.randomUUID(), nodeId, null,
                                ScenarioFailureType.POD_FAILURE, Map.of(), 60, 5,
                                null, null, Map.of("strategy", "restart"), List.of()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.creatorIdentity").value("user:" + engineer.getId()));

        // 5. Cross-tenant denial (403)
        mockMvc.perform(get("/api/v1/topologies/{id}", topologyId)
                        .header("Authorization", "Bearer " + validJwt)
                        .header(DigitalTwinController.TENANT_HEADER, tenantBId.toString()))
                .andExpect(status().isForbidden());

        // 6. Insufficient permission denial (VIEWER denied simulation.create -> 403)
        activeMembership.replaceRoles(Set.of(viewerRole));
        mockMvc.perform(post("/api/v1/topologies/{id}/scenarios", topologyId)
                        .header("Authorization", "Bearer " + validJwt)
                        .header(DigitalTwinController.TENANT_HEADER, tenantAId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateScenarioRequest(
                                "az-loss", null, ScenarioFailureType.POD_FAILURE,
                                nodeId, Map.of(), CriticalityLevel.HIGH, true))))
                .andExpect(status().isForbidden());

        // 7. Suspended and Revoked membership denial (403)
        activeMembership.updateStatus(MembershipStatus.SUSPENDED);
        mockMvc.perform(get("/api/v1/topologies/{id}", topologyId)
                        .header("Authorization", "Bearer " + validJwt)
                        .header(DigitalTwinController.TENANT_HEADER, tenantAId.toString()))
                .andExpect(status().isForbidden());

        activeMembership.updateStatus(MembershipStatus.REVOKED);
        mockMvc.perform(get("/api/v1/topologies/{id}", topologyId)
                        .header("Authorization", "Bearer " + validJwt)
                        .header(DigitalTwinController.TENANT_HEADER, tenantAId.toString()))
                .andExpect(status().isForbidden());

        // 8. Connector mTLS compatibility on Digital Twin + inability to access human-only routes
        X509Certificate mockCert = mock(X509Certificate.class);
        when(mockCert.getEncoded()).thenReturn("connector-cert-bytes".getBytes(StandardCharsets.UTF_8));
        String fingerprint = ConnectorAuthenticationService.sha256Fingerprint(mockCert);
        Connector connector = new Connector(
                UUID.randomUUID(), tenantA, projectA, envA, ConnectorStatus.ACTIVE);
        connector.updateCertificate(fingerprint, Instant.now().plusSeconds(3600), "pubKeyBase64");
        when(connectorRepository.findByCertificateFingerprint(fingerprint)).thenReturn(Optional.of(connector));

        mockMvc.perform(get("/api/v1/topologies/{id}", topologyId)
                        .requestAttr(ConnectorAuthenticationService.X509_ATTRIBUTE, new X509Certificate[]{mockCert})
                        .header(DigitalTwinController.TENANT_HEADER, tenantAId.toString()))
                .andExpect(status().isOk());

        // Connector certificate CANNOT access human-only /api/v1/me or /api/v1/topologies/{id}/experiments
        mockMvc.perform(get("/api/v1/me")
                        .requestAttr(ConnectorAuthenticationService.X509_ATTRIBUTE, new X509Certificate[]{mockCert}))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/topologies/{id}/experiments", topologyId)
                        .requestAttr(ConnectorAuthenticationService.X509_ATTRIBUTE, new X509Certificate[]{mockCert})
                        .header(DigitalTwinController.TENANT_HEADER, tenantAId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());

        // Connector cross-environment isolation enforced
        AuthorizedTenantContext connectorCtx = new AuthorizedTenantContext(tenantAId, envAId, connector.getId());
        assertThat(connectorCtx.actorIdentity()).isEqualTo("connector:" + connector.getId());
        assertThatThrownBy(() -> connectorCtx.requireEnvironmentAccess(envBId))
                .isInstanceOf(SecurityException.class);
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
