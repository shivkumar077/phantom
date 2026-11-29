package io.phantom.connector.experiment;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Append-only customer-local audit log for experiment execution runtime security and lifecycle events.
 * Never logs secrets, private keys, or raw bearer/enrollment tokens.
 */
public final class ExperimentAuditLog {

    public enum EventType {
        CONTRACT_RECEIVED,
        CONTRACT_ACCEPTED,
        CONTRACT_REJECTED,
        SIGNATURE_VALIDATED,
        POLICY_EVALUATED,
        POLICY_UPDATED,
        EXECUTION_QUEUED,
        WORKLOAD_PROVISIONED,
        WORKLOAD_STARTED,
        EXECUTION_COMPLETED,
        EXECUTION_FAILED,
        CANCELLATION_REQUESTED,
        CANCELLATION_OBSERVED,
        CLEANUP_COMPLETED,
        CLEANUP_FAILED,
        KILL_SWITCH_ACTIVATED
    }

    public record AuditEntry(
            UUID eventId,
            UUID executionId,
            UUID contractId,
            UUID environmentId,
            EventType eventType,
            String outcome,
            String detail,
            Instant timestamp
    ) {
    }

    private final List<AuditEntry> entries = Collections.synchronizedList(new ArrayList<>());

    public AuditEntry record(
            UUID executionId,
            UUID contractId,
            UUID environmentId,
            EventType eventType,
            String outcome,
            String detail,
            Instant timestamp
    ) {
        Objects.requireNonNull(eventType, "eventType must not be null");
        Objects.requireNonNull(outcome, "outcome must not be null");
        AuditEntry entry = new AuditEntry(
                UUID.randomUUID(),
                executionId,
                contractId,
                environmentId,
                eventType,
                outcome,
                detail == null ? "" : detail,
                timestamp == null ? Instant.now() : timestamp
        );
        entries.add(entry);
        return entry;
    }

    public List<AuditEntry> snapshot() {
        synchronized (entries) {
            return List.copyOf(entries);
        }
    }
}
