package io.phantom.controlplane.domain.governance;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.CreateExperimentRequest;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.ExperimentResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.SafetyPolicyResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.UpsertSafetyPolicyRequest;
import io.phantom.controlplane.domain.identity.HumanIdentityService;
import io.phantom.controlplane.domain.identity.HumanPrincipal;
import io.phantom.controlplane.domain.identity.SecurityConfiguration;
import io.phantom.controlplane.domain.topology.CriticalityLevel;
import io.phantom.controlplane.domain.topology.DigitalTwinController;
import io.phantom.controlplane.domain.topology.ScenarioFailureType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
@Import(SecurityConfiguration.class)
class ChaosGovernanceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private HumanIdentityService identityService;

    @MockitoBean
    private ChaosGovernanceService governanceService;

    @Test
    void enforcesOidcAuthRbacAndServesGovernanceEndpoints() throws Exception {
        UUID topologyId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();

        // Missing JWT -> 401 from OAuth2 Resource Server filter chain
        mockMvc.perform(get("/api/v1/topologies/{t}/experiments/{e}", topologyId, UUID.randomUUID())
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString()))
                .andExpect(status().isUnauthorized());

        Jwt validJwt = Jwt.withTokenValue("valid-token")
                .header("alg", "RS256")
                .subject("sub-alice")
                .issuer("https://idp.example")
                .audience(List.of("phantom-api"))
                .issuedAt(Instant.now().minusSeconds(10))
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        when(jwtDecoder.decode("valid-token")).thenReturn(validJwt);

        // Unauthorized tenant / missing permission -> 403
        doThrow(new AccessDeniedException("Missing permission"))
                .when(identityService).authorizeTenantAction(any(), eq(tenantId), eq("experiment.read"), any());
        mockMvc.perform(get("/api/v1/topologies/{t}/experiments/{e}", topologyId, UUID.randomUUID())
                        .header("Authorization", "Bearer valid-token")
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString()))
                .andExpect(status().isForbidden());

        UUID userId = UUID.randomUUID();
        HumanPrincipal principal = new HumanPrincipal(
                userId, "https://idp.example", "sub-alice", "Alice", tenantId,
                Set.of("policy.manage", "experiment.create"));
        doReturn(principal).when(identityService)
                .authorizeTenantAction(any(), eq(tenantId), eq("policy.manage"), any());
        doReturn(principal).when(identityService)
                .authorizeTenantAction(any(), eq(tenantId), eq("experiment.create"), any());

        when(governanceService.upsertPolicy(eq(principal), eq(null), any()))
                .thenReturn(new SafetyPolicyResponse(
                        UUID.randomUUID(), tenantId, null, 1L, true, true,
                        60, 5, new BigDecimal("50.00"), 1, false, true, false, true));

        mockMvc.perform(put("/api/v1/safety-policy")
                        .header("Authorization", "Bearer valid-token")
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpsertSafetyPolicyRequest(
                                true, true, List.of("STAGING"), List.of("POD_FAILURE"),
                                List.of("CONTAINER"), List.of(), List.of(),
                                60, 5, new BigDecimal("50.00"), 1, false, true, false, true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.prohibitProduction").value(true));

        UUID expId = UUID.randomUUID();
        when(governanceService.createExperiment(eq(principal), eq(topologyId), any()))
                .thenReturn(new ExperimentResponse(
                        expId, tenantId, UUID.randomUUID(), topologyId,
                        UUID.randomUUID(), UUID.randomUUID(), null, "pod-fail",
                        ScenarioFailureType.POD_FAILURE, 60, 5, CriticalityLevel.MEDIUM,
                        BigDecimal.ZERO, "user:" + userId, 1L,
                        ExperimentLifecycleState.PROPOSED, List.of(), Instant.now(), Instant.now()));

        mockMvc.perform(post("/api/v1/topologies/{t}/experiments", topologyId)
                        .header("Authorization", "Bearer valid-token")
                        .header(DigitalTwinController.TENANT_HEADER, tenantId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateExperimentRequest(
                                "pod-fail", null, UUID.randomUUID(), UUID.randomUUID(), null,
                                ScenarioFailureType.POD_FAILURE, Map.of(), 60, 5,
                                null, null, Map.of("strategy", "restart"), List.of()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lifecycleState").value("PROPOSED"))
                .andExpect(jsonPath("$.creatorIdentity").value("user:" + userId));
    }
}
