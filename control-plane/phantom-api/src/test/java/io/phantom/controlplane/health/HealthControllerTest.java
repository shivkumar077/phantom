package io.phantom.controlplane.health;

import io.phantom.controlplane.config.PhantomProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class HealthControllerTest {

    private final HealthEndpoint healthEndpoint = mock(HealthEndpoint.class);
    private final PhantomProperties properties = new PhantomProperties(
            "phantom-api",
            "test",
            List.of("http://localhost:5173")
    );
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new HealthController(new HealthService(healthEndpoint, properties)))
            .build();

    @Test
    void healthEndpointReturnsOkWhenUp() throws Exception {
        when(healthEndpoint.health()).thenReturn(Health.up().build());

        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.application").value("phantom-api"))
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }

    @Test
    void healthEndpointReturnsServiceUnavailableWhenDown() throws Exception {
        when(healthEndpoint.health()).thenReturn(Health.down().build());

        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.application").value("phantom-api"))
                .andExpect(jsonPath("$.status").value("DOWN"));
    }
}
