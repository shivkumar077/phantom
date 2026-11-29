package io.phantom.controlplane.domain.identity;

import io.phantom.controlplane.domain.connector.Connector;
import io.phantom.controlplane.domain.connector.ConnectorRepository;
import io.phantom.controlplane.domain.connector.ConnectorStatus;
import io.phantom.controlplane.domain.environment.EnvironmentStatus;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.environment.ExecutionEnvironmentRepository;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.project.ProjectRepository;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import io.phantom.controlplane.domain.topology.DigitalTwinController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({WorkspaceCatalogController.class, IdentityRbacController.class})
@Import(SecurityConfiguration.class)
class WorkspaceCatalogAndRbacAuditTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private JwtDecoder jwtDecoder;
    @MockitoBean private HumanIdentityService identityService;
    @MockitoBean private ProjectRepository projectRepository;
    @MockitoBean private ExecutionEnvironmentRepository environmentRepository;
    @MockitoBean private ConnectorRepository connectorRepository;

    @Test
    void enforcesOidcRbacAndTenantIsolationOnCatalogAndAuditEndpoints() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        // Missing JWT -> 401
        mockMvc.perform(get("/api/v1/projects")
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString()))
                .andExpect(status().isUnauthorized());

        Jwt jwt = Jwt.withTokenValue("tok")
                .header("alg", "RS256")
                .issuer("https://idp.example")
                .subject("sub-alice")
                .audience(List.of("phantom-api"))
                .issuedAt(Instant.now().minusSeconds(10))
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        when(jwtDecoder.decode("tok")).thenReturn(jwt);

        HumanPrincipal principal = new HumanPrincipal(
                userId, "https://idp.example", "sub-alice", "Alice", tenantId,
                Set.of("project.read", "topology.read", "audit.read"));
        when(identityService.authorizeTenantAction(any(), eq(tenantId), eq("project.read"), any()))
                .thenReturn(principal);
        when(identityService.authorizeTenantAction(any(), eq(tenantId), eq("topology.read"), any()))
                .thenReturn(principal);

        Tenant tenant = new Tenant(tenantId, "Acme", "acme", TenantStatus.ACTIVE);
        Project project = new Project(UUID.randomUUID(), tenant, "Payments", "payments", null);
        ExecutionEnvironment env = new ExecutionEnvironment(
                UUID.randomUUID(), tenant, project, "staging", EnvironmentType.STAGING, EnvironmentStatus.ACTIVE);
        Connector connector = new Connector(UUID.randomUUID(), tenant, project, env, ConnectorStatus.ACTIVE);
        connector.updateCertificate("secret-fp", Instant.now().plusSeconds(3600), "secret-pubkey");

        when(projectRepository.findAllByTenantId(tenantId)).thenReturn(List.of(project));
        when(environmentRepository.findAllByTenantId(tenantId)).thenReturn(List.of(env));
        when(connectorRepository.findAllByTenantId(tenantId)).thenReturn(List.of(connector));
        when(identityService.listRbacAuditEvents(any(), eq(tenantId))).thenReturn(List.of(
                new RbacAuditEvent(UUID.randomUUID(), tenantId, userId, "project.read",
                        "tenant:" + tenantId + ":projects", "ALLOWED", Map.of(), Instant.now())));

        mockMvc.perform(get("/api/v1/projects")
                        .header("Authorization", "Bearer tok")
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Payments"));

        mockMvc.perform(get("/api/v1/environments")
                        .header("Authorization", "Bearer tok")
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("staging"));

        mockMvc.perform(get("/api/v1/connectors")
                        .header("Authorization", "Bearer tok")
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$[0].certificateFingerprint").doesNotExist())
                .andExpect(jsonPath("$[0].publicKeyBase64").doesNotExist());

        mockMvc.perform(get("/api/v1/rbac/audit-events")
                        .header("Authorization", "Bearer tok")
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].action").value("project.read"));

        // Cross-tenant / missing permission -> 403
        UUID otherTenant = UUID.randomUUID();
        when(identityService.authorizeTenantAction(any(), eq(otherTenant), any(), any()))
                .thenThrow(new AccessDeniedException("Cross-tenant denied"));
        mockMvc.perform(get("/api/v1/projects")
                        .header("Authorization", "Bearer tok")
                        .header(DigitalTwinController.TENANT_HEADER, otherTenant.toString()))
                .andExpect(status().isForbidden());
    }
}
