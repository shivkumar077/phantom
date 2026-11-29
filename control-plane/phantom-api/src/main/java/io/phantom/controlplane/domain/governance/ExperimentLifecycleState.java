package io.phantom.controlplane.domain.governance;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Explicit lifecycle states for governed chaos experiment proposals.
 * In M9.2 (governance-only), EXECUTING cannot be entered.
 */
public enum ExperimentLifecycleState {
    DRAFT,
    PROPOSED,
    VALIDATING,
    AWAITING_APPROVAL,
    APPROVED,
    REJECTED,
    EXPIRED,
    CANCELLED,
    READY_FOR_EXECUTION,
    EXECUTING,
    ABORT_REQUESTED,
    ABORTED,
    COMPLETED,
    FAILED;

    private static final Map<ExperimentLifecycleState, Set<ExperimentLifecycleState>> ALLOWED = buildTransitions();

    public boolean canTransitionTo(ExperimentLifecycleState target) {
        if (target == EXECUTING) {
            // M9.2 strictly forbids entering EXECUTING
            return false;
        }
        return ALLOWED.getOrDefault(this, Set.of()).contains(target);
    }

    private static Map<ExperimentLifecycleState, Set<ExperimentLifecycleState>> buildTransitions() {
        EnumMap<ExperimentLifecycleState, Set<ExperimentLifecycleState>> m =
                new EnumMap<>(ExperimentLifecycleState.class);
        m.put(DRAFT, EnumSet.of(PROPOSED, VALIDATING, CANCELLED));
        m.put(PROPOSED, EnumSet.of(VALIDATING, CANCELLED));
        m.put(VALIDATING, EnumSet.of(AWAITING_APPROVAL, REJECTED, CANCELLED, DRAFT));
        m.put(AWAITING_APPROVAL, EnumSet.of(APPROVED, REJECTED, EXPIRED, CANCELLED, DRAFT));
        m.put(APPROVED, EnumSet.of(READY_FOR_EXECUTION, AWAITING_APPROVAL, EXPIRED, CANCELLED, ABORT_REQUESTED));
        m.put(READY_FOR_EXECUTION, EnumSet.of(AWAITING_APPROVAL, EXPIRED, CANCELLED, ABORT_REQUESTED));
        m.put(ABORT_REQUESTED, EnumSet.of(ABORTED));
        m.put(REJECTED, EnumSet.of(DRAFT, CANCELLED));
        m.put(EXPIRED, EnumSet.of(DRAFT, CANCELLED));
        m.put(CANCELLED, EnumSet.noneOf(ExperimentLifecycleState.class));
        m.put(ABORTED, EnumSet.noneOf(ExperimentLifecycleState.class));
        m.put(COMPLETED, EnumSet.noneOf(ExperimentLifecycleState.class));
        m.put(FAILED, EnumSet.noneOf(ExperimentLifecycleState.class));
        m.put(EXECUTING, EnumSet.of(ABORT_REQUESTED, COMPLETED, FAILED));
        return Map.copyOf(m);
    }
}
