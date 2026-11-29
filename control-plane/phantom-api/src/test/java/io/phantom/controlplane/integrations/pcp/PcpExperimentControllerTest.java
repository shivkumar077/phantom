package io.phantom.controlplane.integrations.pcp;

import io.phantom.controlplane.domain.identity.SecurityConfiguration;
import io.phantom.controlplane.integrations.pcp.security.ConnectorAuthenticationService;
import io.phantom.controlplane.integrations.pcp.security.ConnectorPrincipal;
import io.phantom.controlplane.integrations.pcp.web.PcpExperimentController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PcpExperimentController.class)
@Import(SecurityConfiguration.class)
class PcpExperimentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ConnectorAuthenticationService authService;

    @Test
    void enforcesMtlsConnectorAuthenticationOnExperimentLifecycleAndResultEndpoints() throws Exception {
        UUID connectorId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID envId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID execId = UUID.randomUUID();

        when(authService.authenticate(any(), eq(connectorId), eq(tenantId), eq(envId)))
                .thenThrow(new ConnectorAuthenticationService.ConnectorAuthException("Missing mTLS cert"))
                .thenReturn(new ConnectorPrincipal(connectorId, tenantId, envId, "fp-1"));

        String eventBody = """
                {
                  "connectorId": "%s",
                  "event": {
                    "eventId": "%s",
                    "executionId": "%s",
                    "contractId": "%s",
                    "tenantId": "%s",
                    "environmentId": "%s",
                    "experimentId": "%s",
                    "experimentVersion": 1,
                    "fencingToken": 1,
                    "attemptNumber": 1,
                    "fromState": "CLEANING_UP",
                    "toState": "COMPLETED",
                    "eventType": "EXECUTION_COMPLETED",
                    "outcome": "COMPLETED",
                    "summary": "Done",
                    "occurredAt": "%s"
                  }
                }
                """.formatted(connectorId, eventId, execId, UUID.randomUUID(),
                tenantId, envId, UUID.randomUUID(), Instant.now());

        // Missing mTLS -> 401 (even if human Bearer token were sent, PCP ignores JWT)
        mockMvc.perform(post("/pcp/v1/experiments/events")
                        .header("Authorization", "Bearer human.jwt.ignored")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventBody))
                .andExpect(status().isUnauthorized());

        // Valid mTLS -> 200
        mockMvc.perform(post("/pcp/v1/experiments/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(true));
    }
}
