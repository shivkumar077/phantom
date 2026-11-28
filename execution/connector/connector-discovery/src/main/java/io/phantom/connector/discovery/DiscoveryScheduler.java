package io.phantom.connector.discovery;

import io.phantom.connector.protocol.ControlPlaneClient;
import io.phantom.connector.protocol.ControlPlaneClientException;
import io.phantom.connector.protocol.ObservationIngestionContracts.IngestObservationsBatchRequest;
import io.phantom.connector.protocol.ObservationIngestionContracts.IngestObservationsBatchResponse;
import io.phantom.connector.protocol.ObservationIngestionContracts.ObservationItem;
import io.phantom.connector.protocol.PcpProtocol;
import io.phantom.connector.protocol.PcpRequestMetadata;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Coordinates manual and scheduled infrastructure discovery runs inside the customer perimeter.
 * Enforces deadlines, cancellation, bounded retry with backoff, metadata filtering,
 * and bounded batch transmission over the authenticated outbound {@link ControlPlaneClient}.
 */
public final class DiscoveryScheduler implements AutoCloseable {

    public static final int DEFAULT_MAX_BATCH_SIZE = 100;

    private final DiscoveryAdapterRegistry registry;
    private final ControlPlaneClient controlPlaneClient;
    private final ExecutorService workerExecutor;
    private final ScheduledExecutorService scheduledExecutor;
    private final Clock clock;
    private final int maxRetries;
    private final Duration initialBackoff;
    private final int maxBatchSize;
    private final Map<UUID, DiscoveryContext> activeContexts = new ConcurrentHashMap<>();

    public DiscoveryScheduler(
            DiscoveryAdapterRegistry registry,
            ControlPlaneClient controlPlaneClient,
            int maxRetries,
            Duration initialBackoff
    ) {
        this(registry, controlPlaneClient, maxRetries, initialBackoff, DEFAULT_MAX_BATCH_SIZE, Clock.systemUTC());
    }

    public DiscoveryScheduler(
            DiscoveryAdapterRegistry registry,
            ControlPlaneClient controlPlaneClient,
            int maxRetries,
            Duration initialBackoff,
            int maxBatchSize,
            Clock clock
    ) {
        this.registry = Objects.requireNonNull(registry, "registry must not be null");
        this.controlPlaneClient = Objects.requireNonNull(controlPlaneClient, "controlPlaneClient must not be null");
        if (maxRetries < 0 || maxRetries > 5) {
            throw new IllegalArgumentException("maxRetries must be between 0 and 5");
        }
        if (maxBatchSize < 1 || maxBatchSize > DEFAULT_MAX_BATCH_SIZE) {
            throw new IllegalArgumentException("maxBatchSize must be between 1 and " + DEFAULT_MAX_BATCH_SIZE);
        }
        this.maxRetries = maxRetries;
        this.initialBackoff = Objects.requireNonNull(initialBackoff, "initialBackoff must not be null");
        this.maxBatchSize = maxBatchSize;
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.workerExecutor = Executors.newCachedThreadPool();
        this.scheduledExecutor = Executors.newSingleThreadScheduledExecutor();
    }

    /**
     * Executes a single discovery run (manual or scheduled) and submits normalized observations
     * in bounded idempotent batches to PHANTOM SaaS.
     */
    public DiscoveryResult runDiscovery(DiscoveryContext context) {
        Objects.requireNonNull(context, "context must not be null");
        Instant startedAt = Instant.now(clock);
        activeContexts.put(context.discoveryId(), context);
        try {
            DiscoveryAdapter adapter = registry.requireAdapter(context.sourceType());
            adapter.validateConfiguration(context);

            List<NormalizedObservation> observations = executeWithRetryAndDeadline(adapter, context);
            submitBatches(context, observations);

            return new DiscoveryResult(
                    context.discoveryId(),
                    context.sourceType(),
                    startedAt,
                    Instant.now(clock),
                    observations.size(),
                    0,
                    DiscoveryStatus.COMPLETE,
                    observations,
                    "Completed " + context.mode() + " discovery for " + context.sourceType()
            );
        } catch (PartialDiscoveryException partial) {
            List<NormalizedObservation> partialObs = partial.getPartialObservations();
            if (!partialObs.isEmpty()) {
                submitBatches(context, partialObs);
            }
            return new DiscoveryResult(
                    context.discoveryId(),
                    context.sourceType(),
                    startedAt,
                    Instant.now(clock),
                    partialObs.size(),
                    partial.getErrorCount(),
                    DiscoveryStatus.PARTIAL,
                    partialObs,
                    partial.getMessage()
            );
        } catch (DiscoveryContext.DiscoveryCancelledException ex) {
            return failedResult(context, startedAt, DiscoveryStatus.CANCELLED, ex.getMessage());
        } catch (DiscoveryContext.DiscoveryTimeoutException ex) {
            return failedResult(context, startedAt, DiscoveryStatus.TIMED_OUT, ex.getMessage());
        } catch (RuntimeException ex) {
            return failedResult(context, startedAt, DiscoveryStatus.FAILED, ex.getMessage());
        } finally {
            activeContexts.remove(context.discoveryId());
        }
    }

    /**
     * Schedules periodic discovery starting with FULL mode on the first run and
     * transitioning subsequent runs to INCREMENTAL mode.
     */
    public ScheduledFuture<?> schedulePeriodicDiscovery(
            UUID tenantId,
            UUID projectId,
            UUID environmentId,
            UUID connectorId,
            DiscoverySource source,
            Duration interval,
            Duration runTimeout,
            Map<String, String> localConfig
    ) {
        Objects.requireNonNull(interval, "interval must not be null");
        Objects.requireNonNull(runTimeout, "runTimeout must not be null");
        AtomicBoolean firstRun = new AtomicBoolean(true);

        return scheduledExecutor.scheduleWithFixedDelay(() -> {
            DiscoveryMode mode = firstRun.getAndSet(false)
                    ? DiscoveryMode.FULL
                    : DiscoveryMode.INCREMENTAL;
            DiscoveryContext ctx = new DiscoveryContext(
                    tenantId,
                    projectId,
                    environmentId,
                    UUID.randomUUID(),
                    connectorId,
                    source,
                    mode,
                    Instant.now(clock).plus(runTimeout),
                    localConfig
            );
            runDiscovery(ctx);
        }, 0L, Math.max(1L, interval.toMillis()), TimeUnit.MILLISECONDS);
    }

    public boolean cancel(UUID discoveryId) {
        DiscoveryContext ctx = activeContexts.get(discoveryId);
        if (ctx != null) {
            ctx.cancel();
            return true;
        }
        return false;
    }

    private List<NormalizedObservation> executeWithRetryAndDeadline(
            DiscoveryAdapter adapter,
            DiscoveryContext context
    ) {
        int attempt = 0;
        while (true) {
            context.checkActive(Instant.now(clock));
            long remainingMs = Math.max(1L, Duration.between(Instant.now(clock), context.deadline()).toMillis());
            Future<List<NormalizedObservation>> future = workerExecutor.submit(() -> adapter.discover(context));
            try {
                List<NormalizedObservation> raw = future.get(remainingMs, TimeUnit.MILLISECONDS);
                context.checkActive(Instant.now(clock));
                return raw == null ? List.of() : List.copyOf(raw);
            } catch (TimeoutException ex) {
                future.cancel(true);
                throw new DiscoveryContext.DiscoveryTimeoutException(
                        "Discovery " + context.discoveryId() + " timed out");
            } catch (InterruptedException ex) {
                future.cancel(true);
                Thread.currentThread().interrupt();
                throw new DiscoveryContext.DiscoveryCancelledException(
                        "Discovery " + context.discoveryId() + " interrupted");
            } catch (ExecutionException ex) {
                Throwable cause = ex.getCause();
                if (cause instanceof PartialDiscoveryException partial) {
                    throw partial;
                }
                if (cause instanceof DiscoveryContext.DiscoveryCancelledException cancelled) {
                    throw cancelled;
                }
                if (cause instanceof DiscoveryContext.DiscoveryTimeoutException timedOut) {
                    throw timedOut;
                }
                if (attempt >= maxRetries || context.isCancelled() || context.isExpired(Instant.now(clock))) {
                    if (cause instanceof RuntimeException runtime) {
                        throw runtime;
                    }
                    throw new IllegalStateException("Discovery failed", cause);
                }
            }
            sleepBackoff(attempt, context);
            attempt++;
        }
    }

    private void submitBatches(DiscoveryContext context, List<NormalizedObservation> observations) {
        if (observations.isEmpty()) {
            return;
        }
        int batchIndex = 0;
        for (int i = 0; i < observations.size(); i += maxBatchSize) {
            context.checkActive(Instant.now(clock));
            List<NormalizedObservation> slice = observations.subList(i, Math.min(i + maxBatchSize, observations.size()));
            List<ObservationItem> items = new ArrayList<>(slice.size());
            for (NormalizedObservation obs : slice) {
                items.add(new ObservationItem(
                        obs.resourceIdentifier(),
                        obs.resourceType(),
                        obs.displayName(),
                        obs.provider(),
                        obs.region(),
                        obs.availabilityZone(),
                        obs.observedLifecycleState(),
                        obs.sanitizedLabels(),
                        obs.sanitizedMetadata(),
                        obs.observedAt(),
                        obs.sourceFingerprint(),
                        obs.provenance().name(),
                        obs.confidence(),
                        obs.discoveryId()
                ));
            }
            String idempotencyKey = context.discoveryId() + ":batch:" + batchIndex;
            PcpRequestMetadata meta = new PcpRequestMetadata(
                    PcpProtocol.VERSION,
                    UUID.randomUUID(),
                    context.connectorId(),
                    context.tenantId(),
                    context.environmentId(),
                    Instant.now(clock),
                    "disc-" + context.discoveryId() + "-" + batchIndex
            );
            IngestObservationsBatchResponse response = controlPlaneClient.ingestObservations(
                    new IngestObservationsBatchRequest(
                            meta,
                            context.discoveryId(),
                            idempotencyKey,
                            context.sourceType().name(),
                            context.mode().name(),
                            items
                    ));
            if (response == null) {
                throw new ControlPlaneClientException("Empty observation ingestion response", 502, true);
            }
            batchIndex++;
        }
    }

    private void sleepBackoff(int attempt, DiscoveryContext context) {
        long backoffMs = initialBackoff.toMillis() * (1L << Math.min(attempt, 4));
        if (backoffMs <= 0) {
            return;
        }
        try {
            Thread.sleep(backoffMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new DiscoveryContext.DiscoveryCancelledException(
                    "Discovery " + context.discoveryId() + " backoff interrupted");
        }
        context.checkActive(Instant.now(clock));
    }

    private DiscoveryResult failedResult(
            DiscoveryContext context,
            Instant startedAt,
            DiscoveryStatus status,
            String message
    ) {
        return new DiscoveryResult(
                context.discoveryId(),
                context.sourceType(),
                startedAt,
                Instant.now(clock),
                0,
                1,
                status,
                List.of(),
                message
        );
    }

    @Override
    public void close() {
        workerExecutor.shutdownNow();
        scheduledExecutor.shutdownNow();
    }
}
