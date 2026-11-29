package io.phantom.controlplane.domain.topology;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.DigitalTwinAuthException;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateTopologyRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ObservationResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.RecordObservationRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.RegisterNodeRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.SnapshotResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyNodeResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyResponse;
import io.phantom.controlplane.domain.identity.SecurityConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DigitalTwinController.class)
@Import(SecurityConfiguration.class)
class DigitalTwinControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private DigitalTwinAuthorizationService authorizationService;

    @MockitoBean
    private DigitalTwinService digitalTwinService;

    @MockitoBean
    private TopologyReconciliationService reconciliationService;

    @Test
    void rejectsMissingAuthenticationWithUnauthorized() throws Exception {
        UUID projectId = UUID.randomUUID();
        when(authorizationService.authorize(any(), any(), any(), any(), any()))
                .thenThrow(new DigitalTwinAuthException("Missing mTLS client certificate authentication"));

        mockMvc.perform(get("/api/v1/projects/{projectId}/topologies", projectId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
    }

    @Test
    void rejectsUnauthorizedTenantHeaderWithForbidden() throws Exception {
        UUID projectId = UUID.randomUUID();
        UUID unauthorizedTenantId = UUID.randomUUID();
        when(authorizationService.authorize(any(), any(), eq(unauthorizedTenantId), any(), any()))
                .thenThrow(new SecurityException("Authenticated principal is not authorized for tenant"));

        mockMvc.perform(get("/api/v1/projects/{projectId}/topologies", projectId)
                        .header(DigitalTwinController.TENANT_HEADER, unauthorizedTenantId.toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));
    }

    @Test
    void createsTopologyAndRegistersNodeForAuthorizedTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID envId = UUID.randomUUID();
        UUID topologyId = UUID.randomUUID();
        AuthorizedTenantContext auth = new AuthorizedTenantContext(tenantId, envId, UUID.randomUUID());

        when(authorizationService.authorize(any(), any(), eq(tenantId), any(), any())).thenReturn(auth);

        TopologyResponse topology = new TopologyResponse(
                topologyId, tenantId, projectId, envId, "core-infra", "Core graph",
                TopologyLifecycleStatus.ACTIVE, 1L, Instant.now(), Instant.now());

        when(digitalTwinService.createTopology(eq(auth), eq(projectId), any(CreateTopologyRequest.class)))
                .thenReturn(topology);

        mockMvc.perform(post("/api/v1/projects/{projectId}/topologies", projectId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTopologyRequest(envId, "core-infra", "Core graph", null))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(topologyId.toString()))
                .andExpect(jsonPath("$.name").value("core-infra"));

        UUID nodeId = UUID.randomUUID();
        TopologyNodeResponse node = new TopologyNodeResponse(
                nodeId, tenantId, projectId, envId, topologyId, "k8s://prod/api", "Checkout API",
                ComponentType.MICROSERVICE, InfrastructureProvider.KUBERNETES, "us-east-1", null,
                ComponentLifecycleState.ACTIVE, CriticalityLevel.CRITICAL, Map.of(), Map.of(),
                Instant.now(), Instant.now());

        when(digitalTwinService.registerComponent(eq(auth), eq(topologyId), any(RegisterNodeRequest.class)))
                .thenReturn(node);

        mockMvc.perform(post("/api/v1/topologies/{topologyId}/nodes", topologyId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterNodeRequest(
                                        "k8s://prod/api", "Checkout API", ComponentType.MICROSERVICE,
                                        InfrastructureProvider.KUBERNETES, "us-east-1", null,
                                        null, CriticalityLevel.CRITICAL, Map.of(), Map.of()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.componentType").value("MICROSERVICE"));
    }

    @Test
    void rejectsInvalidComponentTypeAndOutOfRangeConfidence() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID topologyId = UUID.randomUUID();
        AuthorizedTenantContext auth = new AuthorizedTenantContext(tenantId, UUID.randomUUID(), UUID.randomUUID());

        when(authorizationService.authorize(any(), any(), eq(tenantId), any(), any())).thenReturn(auth);

        mockMvc.perform(post("/api/v1/topologies/{topologyId}/nodes", topologyId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "externalResourceId": "res-1",
                                  "displayName": "Bad Node",
                                  "componentType": "INVALID_TYPE",
                                  "provider": "AWS"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mockMvc.perform(post("/api/v1/topologies/{topologyId}/observations", topologyId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RecordObservationRequest(
                                        UUID.randomUUID(), "res-1", ComponentType.DATABASE,
                                        ObservationSource.AWS, ComponentLifecycleState.ACTIVE,
                                        new BigDecimal("1.2500"), Instant.now(), null, Map.of()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    @Test
    void recordsObservationCreatesSnapshotAndHandlesNotFound() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID envId = UUID.randomUUID();
        UUID topologyId = UUID.randomUUID();
        UUID snapshotId = UUID.randomUUID();
        AuthorizedTenantContext auth = new AuthorizedTenantContext(tenantId, envId, UUID.randomUUID());

        when(authorizationService.authorize(any(), any(), eq(tenantId), any(), any())).thenReturn(auth);

        ObservationResponse obs = new ObservationResponse(
                UUID.randomUUID(), tenantId, envId, topologyId, "rds-1",
                ComponentType.DATABASE, ObservationSource.AWS, ComponentLifecycleState.ACTIVE,
                new BigDecimal("0.9500"), Instant.now(), Instant.now(), "v1", Map.of());

        when(digitalTwinService.recordObservation(eq(auth), eq(topologyId), any(RecordObservationRequest.class)))
                .thenReturn(obs);

        mockMvc.perform(post("/api/v1/topologies/{topologyId}/observations", topologyId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RecordObservationRequest(
                                        envId, "rds-1", ComponentType.DATABASE,
                                        ObservationSource.AWS, ComponentLifecycleState.ACTIVE,
                                        new BigDecimal("0.9500"), Instant.now(), "v1", Map.of()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.observationSource").value("AWS"));

        SnapshotResponse snap = new SnapshotResponse(
                snapshotId, tenantId, topologyId, 1L, SnapshotStatus.FINALIZED,
                RelationshipProvenance.MANUAL, Map.of(), 2, 1,
                Instant.now(), Instant.now(), List.of(), List.of());

        when(digitalTwinService.createSnapshot(eq(auth), eq(topologyId), any())).thenReturn(snap);
        when(digitalTwinService.getSnapshot(auth, topologyId, snapshotId)).thenReturn(snap);

        mockMvc.perform(post("/api/v1/topologies/{topologyId}/snapshots", topologyId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.snapshotStatus").value("FINALIZED"));

        mockMvc.perform(get("/api/v1/topologies/{topologyId}/snapshots/{snapshotId}", topologyId, snapshotId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versionNumber").value(1));

        when(digitalTwinService.getTopology(auth, topologyId))
                .thenThrow(new TopologyNotFoundException("Not found"));

        mockMvc.perform(get("/api/v1/topologies/{topologyId}", topologyId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString()))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/topologies/{topologyId}/edges/{edgeId}", topologyId, UUID.randomUUID())
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString()))
                .andExpect(status().isNoContent());
    }
}
