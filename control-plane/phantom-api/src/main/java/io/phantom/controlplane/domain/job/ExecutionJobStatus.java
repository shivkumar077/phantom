package io.phantom.controlplane.domain.job;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Authoritative control-plane lifecycle states and valid transitions for {@link ExecutionJob}.
 */
public enum ExecutionJobStatus {
    QUEUED,
    DISPATCHED,
    ACCEPTED,
    PROVISIONING,
    RUNNING,
    COLLECTING_RESULTS,
    COMPLETED,
    FAILED,
    REJECTED,
    EXPIRED,
    CANCELLED,
    TIMED_OUT;

    private static final Map<ExecutionJobStatus, Set<ExecutionJobStatus>> TRANSITIONS = buildTransitions();

    public boolean canTransitionTo(ExecutionJobStatus target) {
        return TRANSITIONS.getOrDefault(this, Set.of()).contains(target);
    }

    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED || this == REJECTED
                || this == EXPIRED || this == CANCELLED || this == TIMED_OUT;
    }

    private static Map<ExecutionJobStatus, Set<ExecutionJobStatus>> buildTransitions() {
        EnumMap<ExecutionJobStatus, Set<ExecutionJobStatus>> map = new EnumMap<>(ExecutionJobStatus.class);
        map.put(QUEUED, EnumSet.of(DISPATCHED, CANCELLED, EXPIRED));
        map.put(DISPATCHED, EnumSet.of(ACCEPTED, REJECTED, EXPIRED, CANCELLED, DISPATCHED));
        map.put(ACCEPTED, EnumSet.of(PROVISIONING, RUNNING, FAILED, TIMED_OUT, CANCELLED));
        map.put(PROVISIONING, EnumSet.of(RUNNING, FAILED, TIMED_OUT, CANCELLED));
        map.put(RUNNING, EnumSet.of(COLLECTING_RESULTS, COMPLETED, FAILED, TIMED_OUT, CANCELLED));
        map.put(COLLECTING_RESULTS, EnumSet.of(COMPLETED, FAILED, TIMED_OUT));
        map.put(COMPLETED, EnumSet.noneOf(ExecutionJobStatus.class));
        map.put(FAILED, EnumSet.noneOf(ExecutionJobStatus.class));
        map.put(REJECTED, EnumSet.noneOf(ExecutionJobStatus.class));
        map.put(EXPIRED, EnumSet.noneOf(ExecutionJobStatus.class));
        map.put(CANCELLED, EnumSet.noneOf(ExecutionJobStatus.class));
        map.put(TIMED_OUT, EnumSet.noneOf(ExecutionJobStatus.class));
        return Map.copyOf(map);
    }
}
