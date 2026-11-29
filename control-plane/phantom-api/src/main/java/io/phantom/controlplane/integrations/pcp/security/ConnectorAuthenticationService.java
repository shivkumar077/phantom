package io.phantom.controlplane.integrations.pcp.security;

import io.phantom.controlplane.domain.connector.Connector;
import io.phantom.controlplane.domain.connector.ConnectorRepository;
import io.phantom.controlplane.domain.connector.ConnectorStatus;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateNotYetValidException;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Authenticates outbound connector requests via mTLS X.509 client certificates.
 * Never trusts connectorId, tenantId, or environmentId from HTTP request bodies alone.
 */
@Service
public class ConnectorAuthenticationService {

    public static final String X509_ATTRIBUTE = "jakarta.servlet.request.X509Certificate";

    private final ConnectorRepository connectorRepository;
    private final Clock clock;

    @Autowired
    public ConnectorAuthenticationService(ConnectorRepository connectorRepository) {
        this(connectorRepository, Clock.systemUTC());
    }

    ConnectorAuthenticationService(ConnectorRepository connectorRepository, Clock clock) {
        this.connectorRepository = connectorRepository;
        this.clock = clock;
    }

    public ConnectorPrincipal authenticate(
            HttpServletRequest request,
            UUID claimedConnectorId,
            UUID claimedTenantId,
            UUID claimedEnvironmentId
    ) {
        X509Certificate[] certs = (X509Certificate[]) request.getAttribute(X509_ATTRIBUTE);
        if (certs == null || certs.length == 0) {
            throw new ConnectorAuthException("Missing mTLS client certificate");
        }
        return authenticateCertificate(certs[0], claimedConnectorId, claimedTenantId, claimedEnvironmentId);
    }

    public ConnectorPrincipal authenticateCertificate(
            X509Certificate clientCert,
            UUID claimedConnectorId,
            UUID claimedTenantId,
            UUID claimedEnvironmentId
    ) {
        Instant now = Instant.now(clock);
        try {
            clientCert.checkValidity(Date.from(now));
        } catch (CertificateExpiredException | CertificateNotYetValidException ex) {
            throw new ConnectorAuthException("Client certificate is expired or not yet valid");
        }

        String fingerprint = sha256Fingerprint(clientCert);
        Connector connector = connectorRepository.findByCertificateFingerprint(fingerprint)
                .orElseThrow(() -> new ConnectorAuthException("Unregistered client certificate"));

        if (connector.getStatus() == ConnectorStatus.REVOKED
                || connector.getStatus() == ConnectorStatus.QUARANTINED
                || connector.getStatus() == ConnectorStatus.PENDING_ENROLLMENT) {
            throw new ConnectorAuthException("Connector status does not permit access: " + connector.getStatus());
        }
        if (connector.getCertificateExpiresAt() != null
                && !connector.getCertificateExpiresAt().isAfter(now)) {
            throw new ConnectorAuthException("Registered connector certificate has expired");
        }

        if (!connector.getId().equals(claimedConnectorId)
                || !connector.getTenant().getId().equals(claimedTenantId)
                || !connector.getEnvironment().getId().equals(claimedEnvironmentId)) {
            throw new ConnectorAuthException("Certificate identity does not match claimed tenant/environment");
        }

        return new ConnectorPrincipal(
                connector.getId(),
                connector.getTenant().getId(),
                connector.getEnvironment().getId(),
                fingerprint
        );
    }

    public static String sha256Fingerprint(X509Certificate cert) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(cert.getEncoded());
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to compute certificate fingerprint", ex);
        }
    }

    public static class ConnectorAuthException extends RuntimeException {
        public ConnectorAuthException(String message) {
            super(message);
        }
    }
}
