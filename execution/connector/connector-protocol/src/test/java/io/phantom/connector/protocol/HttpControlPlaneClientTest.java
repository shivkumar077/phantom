package io.phantom.connector.protocol;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HttpControlPlaneClientTest {

    @Test
    void serializesHeartbeatAndRetriesBoundedlyOnTransientFailure() {
        AtomicInteger attempts = new AtomicInteger(0);
        PcpTransport flakyTransport = (uri, jsonBody, headers) -> {
            assertThat(jsonBody).contains("\"protocolVersion\":\"pcp/v1\"");
            assertThat(jsonBody).contains("\"lifecycleState\":\"CONNECTED\"");
            if (attempts.incrementAndGet() < 3) {
                throw new IOException("Simulated transient connection reset");
            }
            return new PcpTransport.TransportResponse(
                    200,
                    "{\"protocolVersion\":\"pcp/v1\",\"acknowledged\":true,"
                            + "\"serverTimestamp\":\"2026-11-29T00:00:00Z\","
                            + "\"recommendedPollIntervalSeconds\":30}"
            );
        };

        HttpControlPlaneClient client = new HttpControlPlaneClient(
                URI.create("https://api.phantom.local"),
                flakyTransport,
                3,
                Duration.ofMillis(1)
        );

        HeartbeatContracts.HeartbeatRequest request = new HeartbeatContracts.HeartbeatRequest(
                PcpRequestMetadata.create(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "corr-1"),
                "0.1.0-SNAPSHOT",
                "CONNECTED",
                List.of("PCP_V1"),
                true,
                "OK",
                0
        );

        HeartbeatContracts.HeartbeatResponse response = client.sendHeartbeat(request);
        assertThat(response.acknowledged()).isTrue();
        assertThat(attempts.get()).isEqualTo(3);
    }

    @Test
    void stopsAfterMaxRetriesOnPersistent5xx() {
        AtomicInteger attempts = new AtomicInteger(0);
        PcpTransport failingTransport = (uri, jsonBody, headers) -> {
            attempts.incrementAndGet();
            return new PcpTransport.TransportResponse(503, "{\"errorCode\":\"UNAVAILABLE\"}");
        };

        HttpControlPlaneClient client = new HttpControlPlaneClient(
                URI.create("https://api.phantom.local"),
                failingTransport,
                2,
                Duration.ofMillis(1)
        );

        HeartbeatContracts.HeartbeatRequest request = new HeartbeatContracts.HeartbeatRequest(
                PcpRequestMetadata.create(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "corr-2"),
                "0.1.0-SNAPSHOT",
                "CONNECTED",
                List.of("PCP_V1"),
                true,
                "OK",
                0
        );

        assertThatThrownBy(() -> client.sendHeartbeat(request))
                .isInstanceOf(ControlPlaneClientException.class)
                .hasMessageContaining("503");
        assertThat(attempts.get()).isEqualTo(3); // 1 initial + 2 retries
    }
}
