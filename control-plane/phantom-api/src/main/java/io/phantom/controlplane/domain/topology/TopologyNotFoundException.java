package io.phantom.controlplane.domain.topology;

/**
 * Thrown when a requested Digital Twin resource does not exist within the caller's tenant scope.
 */
public class TopologyNotFoundException extends RuntimeException {

    public TopologyNotFoundException(String message) {
        super(message);
    }
}
