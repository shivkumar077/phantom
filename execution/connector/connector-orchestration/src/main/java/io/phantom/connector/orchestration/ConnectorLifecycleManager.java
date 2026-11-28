package io.phantom.connector.orchestration;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Enforces explicit, valid lifecycle state transitions for the PHANTOM connector.
 */
public final class ConnectorLifecycleManager {

    private static final Map<ConnectorState, Set<ConnectorState>> ALLOWED_TRANSITIONS = buildTransitionTable();

    private final AtomicReference<ConnectorState> state = new AtomicReference<>(ConnectorState.UNREGISTERED);

    public ConnectorState currentState() {
        return state.get();
    }

    public ConnectorState transitionTo(ConnectorState target) {
        Objects.requireNonNull(target, "target state must not be null");
        return state.updateAndGet(current -> {
            Set<ConnectorState> allowed = ALLOWED_TRANSITIONS.getOrDefault(current, Set.of());
            if (!allowed.contains(target)) {
                throw new IllegalStateException(
                        "Invalid connector lifecycle transition: " + current + " -> " + target);
            }
            return target;
        });
    }

    private static Map<ConnectorState, Set<ConnectorState>> buildTransitionTable() {
        EnumMap<ConnectorState, Set<ConnectorState>> table = new EnumMap<>(ConnectorState.class);
        table.put(ConnectorState.UNREGISTERED, EnumSet.of(
                ConnectorState.REGISTRATION_PENDING,
                ConnectorState.QUARANTINED));
        table.put(ConnectorState.REGISTRATION_PENDING, EnumSet.of(
                ConnectorState.AUTHENTICATED,
                ConnectorState.DISCONNECTED,
                ConnectorState.REVOKED,
                ConnectorState.QUARANTINED));
        table.put(ConnectorState.AUTHENTICATED, EnumSet.of(
                ConnectorState.CONNECTED,
                ConnectorState.DISCONNECTED,
                ConnectorState.REVOKED,
                ConnectorState.QUARANTINED));
        table.put(ConnectorState.CONNECTED, EnumSet.of(
                ConnectorState.IDLE,
                ConnectorState.DEGRADED,
                ConnectorState.DISCONNECTED,
                ConnectorState.REVOKED,
                ConnectorState.QUARANTINED));
        table.put(ConnectorState.IDLE, EnumSet.of(
                ConnectorState.JOB_RECEIVED,
                ConnectorState.DEGRADED,
                ConnectorState.DISCONNECTED,
                ConnectorState.REVOKED,
                ConnectorState.QUARANTINED));
        table.put(ConnectorState.DEGRADED, EnumSet.of(
                ConnectorState.CONNECTED,
                ConnectorState.IDLE,
                ConnectorState.DISCONNECTED,
                ConnectorState.REVOKED,
                ConnectorState.QUARANTINED));
        table.put(ConnectorState.DISCONNECTED, EnumSet.of(
                ConnectorState.AUTHENTICATED,
                ConnectorState.CONNECTED,
                ConnectorState.REGISTRATION_PENDING,
                ConnectorState.REVOKED,
                ConnectorState.QUARANTINED));
        table.put(ConnectorState.QUARANTINED, EnumSet.of(ConnectorState.REVOKED));
        table.put(ConnectorState.REVOKED, EnumSet.noneOf(ConnectorState.class));
        return Map.copyOf(table);
    }
}
