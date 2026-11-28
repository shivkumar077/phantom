package io.phantom.controlplane.integrations.pcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.phantom.controlplane.domain.connector.Connector;
import io.phantom.controlplane.domain.connector.ConnectorRepository;
import io.phantom.controlplane.domain.connector.ConnectorStatus;
import io.phantom.controlplane.domain.environment.EnvironmentStatus;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import io.phantom.controlplane.integrations.pcp.security.ConnectorAuthenticationService;
import io.phantom.controlplane.integrations.pcp.service.ConnectorEnrollmentService;
import io.phantom.controlplane.integrations.pcp.service.ConnectorHeartbeatService;
import io.phantom.controlplane.integrations.pcp.service.DiscoveryIngestionService;
import io.phantom.controlplane.integrations.pcp.service.JobDispatchService;
import io.phantom.controlplane.integrations.pcp.web.PcpController;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PcpControllerTest {

    private final ConnectorRepository connectorRepository = mock(ConnectorRepository.class);
    private final ConnectorAuthenticationService authService =
            new ConnectorAuthenticationService(connectorRepository);
    private final ConnectorEnrollmentService enrollmentService = mock(ConnectorEnrollmentService.class);
    private final ConnectorHeartbeatService heartbeatService = mock(ConnectorHeartbeatService.class);
    private final JobDispatchService dispatchService = mock(JobDispatchService.class);
    private final DiscoveryIngestionService discoveryIngestionService = mock(DiscoveryIngestionService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new PcpController(
                    authService, enrollmentService, heartbeatService, dispatchService, discoveryIngestionService))
            .build();
    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    void heartbeatRequiresValidMtlsPrincipal() throws Exception {
        UUID connectorId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID envId = UUID.randomUUID();
        var req = new PcpServerContracts.HeartbeatRequest(
                new PcpServerContracts.RequestMetadata(
                        "pcp/v1", UUID.randomUUID(), connectorId, tenantId, envId, Instant.now(), "corr-1"),
                "0.1.0", "CONNECTED", List.of("PCP_V1"), true, "OK", 0);

        // Missing mTLS cert -> 401
        mockMvc.perform(post("/pcp/v1/heartbeat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        // Valid mTLS cert -> 200
        Tenant tenant = new Tenant(tenantId, "Acme", "acme", TenantStatus.ACTIVE);
        Project project = new Project(UUID.randomUUID(), tenant, "Core", "core", null);
        ExecutionEnvironment env = new ExecutionEnvironment(
                envId, tenant, project, "staging", EnvironmentType.STAGING, EnvironmentStatus.ACTIVE);
        X509Certificate cert = mock(X509Certificate.class);
        when(cert.getEncoded()).thenReturn(new byte[]{10, 20, 30});
        String fp = ConnectorAuthenticationService.sha256Fingerprint(cert);

        Connector active = new Connector(connectorId, tenant, project, env, ConnectorStatus.ACTIVE);
        active.activateEnrollment(fp, Instant.now().plusSeconds(3600), "pub", "Ed25519", "0.1.0", "pcp/v1");
        when(connectorRepository.findByCertificateFingerprint(fp)).thenReturn(Optional.of(active));
        when(heartbeatService.recordHeartbeat(any(), any()))
                .thenReturn(new PcpServerContracts.HeartbeatResponse("pcp/v1", true, Instant.now(), 30));

        mockMvc.perform(post("/pcp/v1/heartbeat")
                        .requestAttr(ConnectorAuthenticationService.X509_ATTRIBUTE, new X509Certificate[]{cert})
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acknowledged").value(true));

        // Cross-tenant observation batch rejected -> 401
        UUID foreignTenantId = UUID.randomUUID();
        UUID discoveryId = UUID.randomUUID();
        var foreignReq = new PcpServerContracts.IngestObservationsBatchRequest(
                new PcpServerContracts.RequestMetadata(
                        "pcp/v1", UUID.randomUUID(), connectorId, foreignTenantId, envId, Instant.now(), "corr-2"),
                discoveryId, discoveryId + ":batch:0", "KUBERNETES", "FULL", List.of());

        mockMvc.perform(post("/pcp/v1/discovery/observations")
                        .requestAttr(ConnectorAuthenticationService.X509_ATTRIBUTE, new X509Certificate[]{cert})
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(foreignReq)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        // Authorized observation batch -> 200
        var validIngest = new PcpServerContracts.IngestObservationsBatchRequest(
                new PcpServerContracts.RequestMetadata(
                        "pcp/v1", UUID.randomUUID(), connectorId, tenantId, envId, Instant.now(), "corr-3"),
                discoveryId, discoveryId + ":batch:0", "KUBERNETES", "FULL", List.of());
        when(discoveryIngestionService.ingestBatch(any(), any()))
                .thenReturn(new PcpServerContracts.IngestObservationsBatchResponse(
                        "pcp/v1", UUID.randomUUID(), discoveryId, discoveryId + ":batch:0",
                        false, 0, 0, 0, "OK", Instant.now()));

        mockMvc.perform(post("/pcp/v1/discovery/observations")
                        .requestAttr(ConnectorAuthenticationService.X509_ATTRIBUTE, new X509Certificate[]{cert})
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(validIngest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.discoveryId").value(discoveryId.toString()));
    }
}
