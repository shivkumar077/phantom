package io.phantom.controlplane.domain.topology;

/**
 * Origin of a topology relationship or snapshot.
 */
public enum RelationshipProvenance {
    MANUAL,
    OBSERVED,
    INFERRED,
    IMPORTED
}
