package io.phantom.controlplane.integrations.pcp.security;

import java.time.Instant;
import java.util.UUID;

/**
 * Provisioning boundary for customer PKI / CA certificate issuance and renewal.
 */
public interface ConnectorCertificateAuthority {

    IssuedCertificate issueCertificate(
            UUID connectorId,
            UUID tenantId,
            UUID environmentId,
            String keyAlgorithm,
            String publicKeyBase64
    );

    IssuedCertificate renewCertificate(
            UUID connectorId,
            String currentFingerprint,
            String publicKeyBase64
    );

    record IssuedCertificate(
            String certificateChainPem,
            String sha256Fingerprint,
            Instant expiresAt
    ) {
    }
}
