package io.phantom.controlplane.domain.topology;

/**
 * Thrown when a Digital Twin operation violates uniqueness or immutability invariants.
 */
public class TopologyConflictException extends RuntimeException {

    public TopologyConflictException(String message) {
        super(message);
    }
}
