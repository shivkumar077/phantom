package io.phantom.controlplane.domain.topology;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.AnalysisDirection;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.BlastRadiusRequest;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.BlastRadiusResponse;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.ComponentExposureResponse;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.ComponentSummary;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.SeverityLabel;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.SinglePointOfFailureResponse;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.TopologyQualitySummary;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.TruncationReason;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.DigitalTwinAuthException;
import io.phantom.controlplane.domain.identity.SecurityConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DependencyIntelligenceController.class)
@Import(SecurityConfiguration.class)
class DependencyIntelligenceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private DigitalTwinAuthorizationService authorizationService;

    @MockitoBean
    private BlastRadiusAnalysisService analysisService;

    @Test
    void enforcesAuthenticationAuthorizationAndInputBounds() throws Exception {
        UUID topologyId = UUID.randomUUID();
        UUID componentId = UUID.randomUUID();

        org.mockito.Mockito.doThrow(new DigitalTwinAuthException("Missing mTLS"))
                .when(authorizationService).authorize(any(), any(), any(), any(), any());
        mockMvc.perform(get("/api/v1/topologies/{id}/analysis/components/{c}/exposure", topologyId, componentId))
                .andExpect(status().isUnauthorized());

        UUID tenantId = UUID.randomUUID();
        org.mockito.Mockito.doThrow(new SecurityException("Unauthorized tenant"))
                .when(authorizationService).authorize(any(), any(), eq(tenantId), any(), any());
        mockMvc.perform(get("/api/v1/topologies/{id}/analysis/components/{c}/exposure", topologyId, componentId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString()))
                .andExpect(status().isForbidden());

        AuthorizedTenantContext auth = new AuthorizedTenantContext(tenantId, UUID.randomUUID(), UUID.randomUUID());
        org.mockito.Mockito.doReturn(auth).when(authorizationService).authorize(any(), any(), eq(tenantId), any(), any());

        // maxDepth = 50 (> HARD_MAX_DEPTH 10) rejected by Bean Validation
        mockMvc.perform(post("/api/v1/topologies/{id}/analysis/blast-radius", topologyId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BlastRadiusRequest(componentId, AnalysisDirection.DOWNSTREAM, 50, 100, null, false))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void servesBlastRadiusExposureAndSpofEndpoints() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID topologyId = UUID.randomUUID();
        UUID componentId = UUID.randomUUID();
        AuthorizedTenantContext auth = new AuthorizedTenantContext(tenantId, UUID.randomUUID(), UUID.randomUUID());
        when(authorizationService.authorize(any(), any(), eq(tenantId), any(), any())).thenReturn(auth);

        ComponentSummary target = new ComponentSummary(
                componentId, "ext://db", "orders-db", ComponentType.DATABASE,
                CriticalityLevel.CRITICAL, ComponentLifecycleState.ACTIVE);
        TopologyQualitySummary quality = new TopologyQualitySummary(1L, null, null, false, 0, 0, 0);

        when(analysisService.analyzeBlastRadius(eq(auth), eq(topologyId), any()))
                .thenReturn(new BlastRadiusResponse(
                        topologyId, target, AnalysisDirection.DOWNSTREAM, 5, 200,
                        false, TruncationReason.NONE, quality, List.of(), List.of(), List.of(), Instant.now()));

        mockMvc.perform(post("/api/v1/topologies/{id}/analysis/blast-radius", topologyId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BlastRadiusRequest(componentId, AnalysisDirection.DOWNSTREAM, 5, 200, null, false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.target.displayName").value("orders-db"));

        when(analysisService.evaluateComponentExposure(auth, topologyId, componentId))
                .thenReturn(new ComponentExposureResponse(
                        topologyId, target, 85.0, SeverityLabel.CRITICAL, 3, 2, 2, 0,
                        false, quality, List.of(), Instant.now()));

        mockMvc.perform(get("/api/v1/topologies/{id}/analysis/components/{c}/exposure", topologyId, componentId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.severityLabel").value("CRITICAL"));

        when(analysisService.detectSinglePointsOfFailure(eq(auth), eq(topologyId), any()))
                .thenReturn(new SinglePointOfFailureResponse(
                        topologyId, quality, 5, false, List.of(), Instant.now()));

        mockMvc.perform(post("/api/v1/topologies/{id}/analysis/single-points-of-failure", topologyId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.componentsEvaluated").value(5));
    }
}
