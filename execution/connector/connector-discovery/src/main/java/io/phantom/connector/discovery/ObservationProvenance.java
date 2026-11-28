package io.phantom.connector.discovery;

/**
 * Distinguishes directly observed facts from explicit configuration or inferred relationships.
 */
public enum ObservationProvenance {
    DIRECTLY_OBSERVED,
    EXPLICIT_CONFIG_RELATIONSHIP,
    INFERRED_RELATIONSHIP
}
