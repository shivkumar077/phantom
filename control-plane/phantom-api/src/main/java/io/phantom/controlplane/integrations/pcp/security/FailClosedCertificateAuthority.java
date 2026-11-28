package io.phantom.controlplane.integrations.pcp.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Default fail-closed CA boundary. Refuses to fabricate production certificates
 * when no real CA integration is configured.
 */
@Component
@ConditionalOnMissingBean(ConnectorCertificateAuthority.class)
public class FailClosedCertificateAuthority implements ConnectorCertificateAuthority {

    @Override
    public IssuedCertificate issueCertificate(
            UUID connectorId,
            UUID tenantId,
            UUID environmentId,
            String keyAlgorithm,
            String publicKeyBase64
    ) {
        throw new IllegalStateException(
                "No ConnectorCertificateAuthority configured; refusing to issue unverified certificate");
    }

    @Override
    public IssuedCertificate renewCertificate(
            UUID connectorId,
            String currentFingerprint,
            String publicKeyBase64
    ) {
        throw new IllegalStateException(
                "No ConnectorCertificateAuthority configured; refusing to renew unverified certificate");
    }
}
