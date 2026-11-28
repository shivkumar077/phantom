package io.phantom.controlplane.domain.topology;

/**
 * Infrastructure hosting provider classification.
 */
public enum InfrastructureProvider {
    AWS,
    AZURE,
    GCP,
    KUBERNETES,
    GITHUB,
    ON_PREMISE,
    HYBRID,
    OTHER,
    UNKNOWN
}
