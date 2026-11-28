package io.phantom.controlplane.domain.topology;

/**
 * Directed relationship types between infrastructure components.
 */
public enum RelationshipType {
    DEPENDS_ON,
    CALLS,
    CONNECTS_TO,
    READS_FROM,
    WRITES_TO,
    PUBLISHES_TO,
    CONSUMES_FROM,
    HOSTED_ON,
    REPLICATES_TO,
    ROUTES_TO,
    STORES_IN,
    BACKED_BY,
    OWNS
}
