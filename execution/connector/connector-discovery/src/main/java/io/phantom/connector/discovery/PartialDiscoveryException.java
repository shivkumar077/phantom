package io.phantom.connector.discovery;

import java.util.List;

/**
 * Signals that a discovery run gathered partial observations while encountering
 * non-fatal resource-level errors (e.g., forbidden or unavailable API groups).
 */
public class PartialDiscoveryException extends RuntimeException {

    private final List<NormalizedObservation> partialObservations;
    private final int errorCount;

    public PartialDiscoveryException(
            String message,
            List<NormalizedObservation> partialObservations,
            int errorCount
    ) {
        super(message);
        this.partialObservations = partialObservations == null ? List.of() : List.copyOf(partialObservations);
        this.errorCount = errorCount;
    }

    public List<NormalizedObservation> getPartialObservations() {
        return partialObservations;
    }

    public int getErrorCount() {
        return errorCount;
    }
}
