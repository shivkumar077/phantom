package io.phantom.connector.discovery;

import java.util.List;

/**
 * Source-independent read-only infrastructure discovery adapter contract.
 * Implementations execute strictly inside the customer's network using least-privilege local credentials.
 */
public interface DiscoveryAdapter {

    DiscoverySource supportedSource();

    void validateConfiguration(DiscoveryContext context);

    List<NormalizedObservation> discover(DiscoveryContext context);
}
