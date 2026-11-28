package io.phantom.connector.discovery;

import io.phantom.connector.protocol.ControlPlaneClient;
import io.phantom.connector.protocol.EnrollContracts;
import io.phantom.connector.protocol.HeartbeatContracts;
import io.phantom.connector.protocol.JobContracts;
import io.phantom.connector.protocol.ObservationIngestionContracts.IngestObservationsBatchRequest;
import io.phantom.connector.protocol.ObservationIngestionContracts.IngestObservationsBatchResponse;
import io.phantom.connector.protocol.PcpProtocol;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DiscoveryFrameworkTest {

    @Test
    void registersAdaptersAndRejectsUnsupportedOrDuplicateSources() {
        DiscoveryAdapter manualAdapter = new StubAdapter(DiscoverySource.MANUAL, List.of());
        DiscoveryAdapterRegistry registry = new DiscoveryAdapterRegistry(List.of(manualAdapter));

        assertThat(registry.supports(DiscoverySource.MANUAL)).isTrue();
        assertThat(registry.requireAdapter(DiscoverySource.MANUAL)).isSameAs(manualAdapter);

        assertThatThrownBy(() -> registry.register(manualAdapter))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> registry.requireAdapter(DiscoverySource.AWS))
                .isInstanceOf(DiscoveryAdapterRegistry.UnsupportedDiscoverySourceException.class);
    }

    @Test
    void filtersSensitiveMetadataAndValidatesNormalizedObservations() {
        UUID discoveryId = UUID.randomUUID();
        NormalizedObservation obs = new NormalizedObservation(
                "k8s://prod/orders-api",
                "MICROSERVICE",
                "Orders API",
                "KUBERNETES",
                "us-east-1",
                "us-east-1a",
                "ACTIVE",
                Map.of("team", "orders", "api_key", "secret-123"),
                Map.of(
                        "runtime", "java21",
                        "db_password", "supersecret",
                        "dsn", "jdbc:postgresql://prod-db:5432/orders",
                        "note", "Bearer my-secret-token-value"
                ),
                Instant.now(),
                "rv:42",
                ObservationProvenance.DIRECTLY_OBSERVED,
                new BigDecimal("0.9500"),
                discoveryId,
                null
        );

        assertThat(obs.sanitizedLabels()).containsExactlyEntriesOf(Map.of("team", "orders"));
        assertThat(obs.sanitizedMetadata()).containsExactlyEntriesOf(Map.of("runtime", "java21"));
        assertThat(ObservationMetadataFilter.sanitizeDiagnostic("Error with Bearer secret-abc"))
                .isEqualTo("Error with Bearer [REDACTED]");
        assertThat(obs.observationKey()).hasSize(64);

        assertThatThrownBy(() -> new NormalizedObservation(
                "res-1", "MICROSERVICE", "Svc", "AWS", null, null, "ACTIVE",
                Map.of(), Map.of(), Instant.now(), null,
                ObservationProvenance.DIRECTLY_OBSERVED, new BigDecimal("1.50"), discoveryId, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void executesDiscoveryWithRetryBatchingAndIdempotencyKeys() {
        List<IngestObservationsBatchRequest> sentBatches = new ArrayList<>();
        ControlPlaneClient stubClient = new StubControlPlaneClient(sentBatches);

        AtomicInteger attempts = new AtomicInteger(0);
        DiscoveryAdapter flakyAdapter = new DiscoveryAdapter() {
            @Override
            public DiscoverySource supportedSource() {
                return DiscoverySource.MANUAL;
            }

            @Override
            public void validateConfiguration(DiscoveryContext context) {
            }

            @Override
            public List<NormalizedObservation> discover(DiscoveryContext context) {
                if (attempts.incrementAndGet() == 1) {
                    throw new IllegalStateException("Transient local API hiccup");
                }
                return List.of(
                        sampleObs(context.discoveryId(), "res-1"),
                        sampleObs(context.discoveryId(), "res-2"),
                        sampleObs(context.discoveryId(), "res-3")
                );
            }
        };

        try (DiscoveryScheduler scheduler = new DiscoveryScheduler(
                new DiscoveryAdapterRegistry(List.of(flakyAdapter)),
                stubClient,
                2,
                Duration.ofMillis(5),
                2,
                java.time.Clock.systemUTC()
        )) {
            DiscoveryContext context = new DiscoveryContext(
                    UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    UUID.randomUUID(), UUID.randomUUID(),
                    DiscoverySource.MANUAL, DiscoveryMode.FULL,
                    Instant.now().plusSeconds(10), Map.of()
            );
            DiscoveryResult result = scheduler.runDiscovery(context);

            assertThat(result.status()).isEqualTo(DiscoveryStatus.SUCCEEDED);
            assertThat(result.observationCount()).isEqualTo(3);
            assertThat(attempts.get()).isEqualTo(2);
            assertThat(sentBatches).hasSize(2);
            assertThat(sentBatches.get(0).idempotencyKey()).endsWith(":batch:0");
            assertThat(sentBatches.get(1).idempotencyKey()).endsWith(":batch:1");
        }
    }

    @Test
    void handlesCancellationAndTimeoutCleanly() {
        ControlPlaneClient stubClient = new StubControlPlaneClient(new ArrayList<>());
        DiscoveryAdapter slowAdapter = new DiscoveryAdapter() {
            @Override
            public DiscoverySource supportedSource() {
                return DiscoverySource.MANUAL;
            }

            @Override
            public void validateConfiguration(DiscoveryContext context) {
            }

            @Override
            public List<NormalizedObservation> discover(DiscoveryContext context) {
                try {
                    Thread.sleep(400);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                context.checkActive(Instant.now());
                return List.of();
            }
        };

        try (DiscoveryScheduler scheduler = new DiscoveryScheduler(
                new DiscoveryAdapterRegistry(List.of(slowAdapter)),
                stubClient,
                0,
                Duration.ZERO
        )) {
            DiscoveryContext expiredCtx = new DiscoveryContext(
                    UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    UUID.randomUUID(), UUID.randomUUID(),
                    DiscoverySource.MANUAL, DiscoveryMode.FULL,
                    Instant.now().plusMillis(30), Map.of()
            );
            DiscoveryResult timedOut = scheduler.runDiscovery(expiredCtx);
            assertThat(timedOut.status()).isEqualTo(DiscoveryStatus.TIMED_OUT);

            DiscoveryContext cancelledCtx = new DiscoveryContext(
                    UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    UUID.randomUUID(), UUID.randomUUID(),
                    DiscoverySource.MANUAL, DiscoveryMode.INCREMENTAL,
                    Instant.now().plusSeconds(5), Map.of()
            );
            cancelledCtx.cancel();
            DiscoveryResult cancelled = scheduler.runDiscovery(cancelledCtx);
            assertThat(cancelled.status()).isEqualTo(DiscoveryStatus.CANCELLED);
        }
    }

    private static NormalizedObservation sampleObs(UUID discoveryId, String id) {
        return new NormalizedObservation(
                id, "MICROSERVICE", id, "KUBERNETES", "us-east-1", null,
                "ACTIVE", Map.of(), Map.of(), Instant.now(), "v1",
                ObservationProvenance.DIRECTLY_OBSERVED, BigDecimal.ONE, discoveryId, null);
    }

    private record StubAdapter(DiscoverySource supportedSource, List<NormalizedObservation> data)
            implements DiscoveryAdapter {
        @Override
        public void validateConfiguration(DiscoveryContext context) {
        }

        @Override
        public List<NormalizedObservation> discover(DiscoveryContext context) {
            return data;
        }
    }

    private record StubControlPlaneClient(List<IngestObservationsBatchRequest> sent)
            implements ControlPlaneClient {
        @Override
        public EnrollContracts.EnrollResponse enroll(EnrollContracts.EnrollRequest request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public HeartbeatContracts.HeartbeatResponse sendHeartbeat(HeartbeatContracts.HeartbeatRequest request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public JobContracts.PollJobsResponse pollJobs(JobContracts.PollJobsRequest request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public JobContracts.AckJobResponse acknowledgeJob(JobContracts.AckJobRequest request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public IngestObservationsBatchResponse ingestObservations(IngestObservationsBatchRequest request) {
            sent.add(request);
            return new IngestObservationsBatchResponse(
                    PcpProtocol.VERSION,
                    UUID.randomUUID(),
                    request.discoveryId(),
                    request.idempotencyKey(),
                    false,
                    request.observations().size(),
                    0,
                    0,
                    "OK",
                    Instant.now()
            );
        }
    }
}
