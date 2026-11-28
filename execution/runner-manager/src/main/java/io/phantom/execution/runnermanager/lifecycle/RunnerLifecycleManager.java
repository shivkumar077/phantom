package io.phantom.execution.runnermanager.lifecycle;

import io.phantom.execution.runnermanager.model.ExecutionResult;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enforces explicit lifecycle transitions and jobId-level idempotency.
 */
public final class RunnerLifecycleManager {

    private static final Map<RunnerState, Set<RunnerState>> ALLOWED_TRANSITIONS = buildTransitions();

    private final Map<UUID, ExecutionRecord> records = new ConcurrentHashMap<>();
    private final Clock clock;

    public RunnerLifecycleManager() {
        this(Clock.systemUTC());
    }

    public RunnerLifecycleManager(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /**
     * Registers a new execution attempt if no active or terminal record exists for jobId.
     *
     * @return true if newly registered, false if jobId already exists (idempotent duplicate)
     */
    public boolean registerIfNew(UUID jobId, String kubernetesJobName) {
        Objects.requireNonNull(jobId, "jobId must not be null");
        Instant now = Instant.now(clock);
        ExecutionRecord initial = new ExecutionRecord(
                jobId, kubernetesJobName, RunnerState.REQUESTED, now, now, null);
        return records.putIfAbsent(jobId, initial) == null;
    }

    public ExecutionRecord transition(UUID jobId, RunnerState target) {
        Objects.requireNonNull(jobId, "jobId must not be null");
        Objects.requireNonNull(target, "target state must not be null");
        return records.compute(jobId, (id, existing) -> {
            if (existing == null) {
                throw new IllegalArgumentException("Unknown jobId: " + id);
            }
            Set<RunnerState> allowed = ALLOWED_TRANSITIONS.getOrDefault(existing.state(), Set.of());
            if (!allowed.contains(target)) {
                throw new IllegalStateException(
                        "Invalid runner lifecycle transition for " + id + ": "
                                + existing.state() + " -> " + target);
            }
            return existing.withState(target, Instant.now(clock));
        });
    }

    public ExecutionRecord recordResult(UUID jobId, ExecutionResult result, RunnerState target) {
        Objects.requireNonNull(result, "result must not be null");
        return records.compute(jobId, (id, existing) -> {
            if (existing == null) {
                throw new IllegalArgumentException("Unknown jobId: " + id);
            }
            Set<RunnerState> allowed = ALLOWED_TRANSITIONS.getOrDefault(existing.state(), Set.of());
            if (!allowed.contains(target)) {
                throw new IllegalStateException(
                        "Invalid runner lifecycle transition for " + id + ": "
                                + existing.state() + " -> " + target);
            }
            return existing.withResult(result, target, Instant.now(clock));
        });
    }

    public Optional<ExecutionRecord> findRecord(UUID jobId) {
        return Optional.ofNullable(records.get(jobId));
    }

    private static Map<RunnerState, Set<RunnerState>> buildTransitions() {
        EnumMap<RunnerState, Set<RunnerState>> map = new EnumMap<>(RunnerState.class);
        map.put(RunnerState.REQUESTED, EnumSet.of(RunnerState.VALIDATING, RunnerState.REJECTED));
        map.put(RunnerState.VALIDATING, EnumSet.of(RunnerState.PROVISIONING, RunnerState.REJECTED));
        map.put(RunnerState.PROVISIONING, EnumSet.of(
                RunnerState.PROVISIONED, RunnerState.FAILED, RunnerState.CLEANUP_PENDING));
        map.put(RunnerState.PROVISIONED, EnumSet.of(
                RunnerState.RUNNING, RunnerState.FAILED, RunnerState.TIMED_OUT, RunnerState.CLEANUP_PENDING));
        map.put(RunnerState.RUNNING, EnumSet.of(
                RunnerState.COLLECTING_RESULTS, RunnerState.TIMED_OUT, RunnerState.FAILED, RunnerState.CLEANUP_PENDING));
        map.put(RunnerState.COLLECTING_RESULTS, EnumSet.of(
                RunnerState.COMPLETED, RunnerState.FAILED, RunnerState.TIMED_OUT, RunnerState.CLEANUP_PENDING));
        map.put(RunnerState.COMPLETED, EnumSet.of(RunnerState.CLEANUP_PENDING, RunnerState.CLEANED_UP));
        map.put(RunnerState.FAILED, EnumSet.of(RunnerState.CLEANUP_PENDING, RunnerState.CLEANED_UP));
        map.put(RunnerState.TIMED_OUT, EnumSet.of(RunnerState.CLEANUP_PENDING, RunnerState.CLEANED_UP));
        map.put(RunnerState.CLEANUP_PENDING, EnumSet.of(RunnerState.CLEANED_UP, RunnerState.FAILED));
        map.put(RunnerState.CLEANED_UP, EnumSet.noneOf(RunnerState.class));
        map.put(RunnerState.REJECTED, EnumSet.noneOf(RunnerState.class));
        return Map.copyOf(map);
    }
}
