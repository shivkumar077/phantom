package io.phantom.controlplane.domain.topology;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.ComponentSummary;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.SeverityLabel;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.DigitalTwinAuthException;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.CreateScenarioRequest;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.ScenarioResponse;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.SimulateScenarioRequest;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.SimulationResultResponse;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.SimulationRunResponse;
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
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ReliabilitySimulationController.class)
@Import(SecurityConfiguration.class)
class ReliabilitySimulationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private DigitalTwinAuthorizationService authorizationService;

    @MockitoBean
    private ReliabilitySimulationService simulationService;

    @Test
    void enforcesAuthAndServesScenarioAndSimulationEndpoints() throws Exception {
        UUID topologyId = UUID.randomUUID();
        doThrow(new DigitalTwinAuthException("Missing mTLS"))
                .when(authorizationService).authorize(any(), any(), any(), any(), any());
        mockMvc.perform(get("/api/v1/topologies/{id}/scenarios", topologyId))
                .andExpect(status().isUnauthorized());

        UUID tenantId = UUID.randomUUID();
        doThrow(new SecurityException("Forbidden tenant"))
                .when(authorizationService).authorize(any(), any(), eq(tenantId), any(), any());
        mockMvc.perform(get("/api/v1/topologies/{id}/scenarios", topologyId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString()))
                .andExpect(status().isForbidden());

        AuthorizedTenantContext auth = new AuthorizedTenantContext(tenantId, UUID.randomUUID(), UUID.randomUUID());
        doReturn(auth).when(authorizationService).authorize(any(), any(), eq(tenantId), any(), any());

        UUID scenarioId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        ScenarioResponse scenario = new ScenarioResponse(
                scenarioId, tenantId, auth.environmentId(), topologyId,
                "db-outage", "Simulate DB outage", ScenarioFailureType.DATABASE_UNAVAILABLE,
                targetId, Map.of(), CriticalityLevel.CRITICAL, 1L, true,
                "connector:" + auth.connectorId(), Instant.now(), Instant.now());

        when(simulationService.createScenario(eq(auth), eq(topologyId), any()))
                .thenReturn(scenario);

        mockMvc.perform(post("/api/v1/topologies/{id}/scenarios", topologyId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateScenarioRequest(
                                "db-outage", "Simulate DB outage",
                                ScenarioFailureType.DATABASE_UNAVAILABLE, targetId,
                                Map.of(), CriticalityLevel.CRITICAL, true))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.failureType").value("DATABASE_UNAVAILABLE"));

        UUID runId = UUID.randomUUID();
        UUID snapshotId = UUID.randomUUID();
        when(simulationService.simulateScenario(eq(auth), eq(topologyId), eq(scenarioId), any()))
                .thenReturn(new SimulationRunResponse(
                        runId, tenantId, auth.environmentId(), topologyId, scenarioId, 1L,
                        snapshotId, 1L, "sim-1", SimulationRunStatus.COMPLETED,
                        SimulationRun.ENGINE_VERSION, SimulationRun.SIMULATION_ONLY_MODE,
                        "digest", false, false, null, Instant.now(), Instant.now()));

        mockMvc.perform(post("/api/v1/topologies/{id}/scenarios/{s}/simulate", topologyId, scenarioId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new SimulateScenarioRequest(snapshotId, "sim-1", 5, 200))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.simulationMode").value("SIMULATION_ONLY"));

        when(simulationService.getSimulationResults(auth, topologyId, runId))
                .thenReturn(new SimulationResultResponse(
                        runId, topologyId, scenario, snapshotId, 1L, SimulationRunStatus.COMPLETED,
                        SimulationRun.ENGINE_VERSION, SimulationRun.SIMULATION_ONLY_MODE,
                        new ComponentSummary(targetId, "ext://db", "orders-db",
                                ComponentType.DATABASE, CriticalityLevel.CRITICAL, ComponentLifecycleState.ACTIVE),
                        80.0, SeverityLabel.CRITICAL, false, List.of(), List.of(), List.of(),
                        List.of(), List.of("Simulated DB outage"), List.of(), List.of(),
                        Instant.now(), Instant.now()));

        mockMvc.perform(get("/api/v1/topologies/{id}/simulations/{r}/results", topologyId, runId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.severityLabel").value("CRITICAL"));
    }
}
