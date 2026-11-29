package io.phantom.controlplane.domain.governance;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.CreateExperimentRequest;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.ExperimentResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.SafetyPolicyResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.UpsertSafetyPolicyRequest;
import io.phantom.controlplane.domain.topology.CriticalityLevel;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.DigitalTwinAuthException;
import io.phantom.controlplane.domain.topology.DigitalTwinController;
import io.phantom.controlplane.domain.topology.ScenarioFailureType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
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
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ChaosGovernanceController.class)
class ChaosGovernanceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private DigitalTwinAuthorizationService authorizationService;

    @MockitoBean
    private ChaosGovernanceService governanceService;

    @Test
    void enforcesAuthAndServesGovernanceEndpoints() throws Exception {
        UUID topologyId = UUID.randomUUID();
        doThrow(new DigitalTwinAuthException("Missing mTLS"))
                .when(authorizationService).authorize(any(), any());
        mockMvc.perform(get("/api/v1/topologies/{t}/experiments/{e}", topologyId, UUID.randomUUID()))
                .andExpect(status().isUnauthorized());

        UUID tenantId = UUID.randomUUID();
        doThrow(new SecurityException("Unauthorized tenant"))
                .when(authorizationService).authorize(any(), eq(tenantId));
        mockMvc.perform(get("/api/v1/topologies/{t}/experiments/{e}", topologyId, UUID.randomUUID())
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString()))
                .andExpect(status().isForbidden());

        AuthorizedTenantContext auth = new AuthorizedTenantContext(tenantId, UUID.randomUUID(), UUID.randomUUID());
        doReturn(auth).when(authorizationService).authorize(any(), eq(tenantId));

        when(governanceService.upsertPolicy(eq(auth), eq(null), any()))
                .thenReturn(new SafetyPolicyResponse(
                        UUID.randomUUID(), tenantId, null, 1L, true, true,
                        60, 5, new BigDecimal("50.00"), 1, false, true, false, true));

        mockMvc.perform(put("/api/v1/safety-policy")
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpsertSafetyPolicyRequest(
                                true, true, List.of("STAGING"), List.of("POD_FAILURE"),
                                List.of("CONTAINER"), List.of(), List.of(),
                                60, 5, new BigDecimal("50.00"), 1, false, true, false, true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.prohibitProduction").value(true));

        UUID expId = UUID.randomUUID();
        when(governanceService.createExperiment(eq(auth), eq(topologyId), any()))
                .thenReturn(new ExperimentResponse(
                        expId, tenantId, auth.environmentId(), topologyId,
                        UUID.randomUUID(), UUID.randomUUID(), null, "pod-fail",
                        ScenarioFailureType.POD_FAILURE, 60, 5, CriticalityLevel.MEDIUM,
                        BigDecimal.ZERO, "connector:" + auth.connectorId(), 1L,
                        ExperimentLifecycleState.PROPOSED, List.of(), Instant.now(), Instant.now()));

        mockMvc.perform(post("/api/v1/topologies/{t}/experiments", topologyId)
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateExperimentRequest(
                                "pod-fail", null, UUID.randomUUID(), UUID.randomUUID(), null,
                                ScenarioFailureType.POD_FAILURE, Map.of(), 60, 5,
                                null, null, Map.of("strategy", "restart"), List.of()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lifecycleState").value("PROPOSED"));
    }
}
