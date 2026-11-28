package io.phantom.connector.identity;

import java.util.Objects;
import java.util.UUID;

/**
 * Immutable identity descriptor for a customer-side PHANTOM connector instance.
 * Does not contain private keys or secret tokens.
 */
public record ConnectorIdentity(
        UUID connectorId,
        UUID tenantId,
        UUID environmentId,
        String keyAlgorithm,
        String publicKeyBase64,
        String certificateThumbprint
) {
    public ConnectorIdentity {
        Objects.requireNonNull(connectorId, "connectorId must not be null");
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(environmentId, "environmentId must not be null");
        if (keyAlgorithm == null || keyAlgorithm.isBlank()) {
            throw new IllegalArgumentException("keyAlgorithm must not be blank");
        }
        if (publicKeyBase64 == null || publicKeyBase64.isBlank()) {
            throw new IllegalArgumentException("publicKeyBase64 must not be blank");
        }
    }
}
