package io.phantom.controlplane.integrations.pcp.security;

import java.util.UUID;

/**
 * Authenticated connector identity derived strictly from mTLS client certificate verification.
 */
public record ConnectorPrincipal(
        UUID connectorId,
        UUID tenantId,
        UUID environmentId,
        String certificateFingerprint
) {
}
