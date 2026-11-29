package io.phantom.controlplane.integrations.pcp.service;

import io.phantom.controlplane.domain.connector.Connector;
import io.phantom.controlplane.domain.connector.ConnectorAuditEvent;
import io.phantom.controlplane.domain.connector.ConnectorAuditEventRepository;
import io.phantom.controlplane.domain.connector.ConnectorEnrollmentToken;
import io.phantom.controlplane.domain.connector.ConnectorEnrollmentTokenRepository;
import io.phantom.controlplane.domain.connector.ConnectorRepository;
import io.phantom.controlplane.domain.connector.ConnectorStatus;
import io.phantom.controlplane.integrations.pcp.security.ConnectorCertificateAuthority;
import io.phantom.controlplane.integrations.pcp.security.ConnectorPrincipal;
import io.phantom.controlplane.integrations.pcp.signing.ManifestSigningKeyProvider;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Handles single-use enrollment token validation, certificate issuance, and certificate renewal.
 */
@Service
public class ConnectorEnrollmentService {

    private final ConnectorEnrollmentTokenRepository tokenRepository;
    private final ConnectorRepository connectorRepository;
    private final ConnectorAuditEventRepository auditRepository;
    private final ConnectorCertificateAuthority certificateAuthority;
    private final ManifestSigningKeyProvider signingKeyProvider;
    private final Clock clock;

    @Autowired
    public ConnectorEnrollmentService(
            ConnectorEnrollmentTokenRepository tokenRepository,
            ConnectorRepository connectorRepository,
            ConnectorAuditEventRepository auditRepository,
            ConnectorCertificateAuthority certificateAuthority,
            ManifestSigningKeyProvider signingKeyProvider
    ) {
        this(tokenRepository, connectorRepository, auditRepository,
                certificateAuthority, signingKeyProvider, Clock.systemUTC());
    }

    ConnectorEnrollmentService(
            ConnectorEnrollmentTokenRepository tokenRepository,
            ConnectorRepository connectorRepository,
            ConnectorAuditEventRepository auditRepository,
            ConnectorCertificateAuthority certificateAuthority,
            ManifestSigningKeyProvider signingKeyProvider,
            Clock clock
    ) {
        this.tokenRepository = tokenRepository;
        this.connectorRepository = connectorRepository;
        this.auditRepository = auditRepository;
        this.certificateAuthority = certificateAuthority;
        this.signingKeyProvider = signingKeyProvider;
        this.clock = clock;
    }

    @Transactional
    public PcpServerContracts.EnrollResponse enroll(PcpServerContracts.EnrollRequest request) {
        Instant now = Instant.now(clock);
        String tokenHash = sha256Hex(request.enrollmentToken());

        ConnectorEnrollmentToken token = tokenRepository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new IllegalArgumentException("Invalid enrollment token"));

        if (!token.isUsable(now)) {
            throw new IllegalStateException("Enrollment token is expired or already used");
        }

        var meta = request.metadata();
        if (!token.getTenant().getId().equals(meta.tenantId())
                || !token.getEnvironment().getId().equals(meta.environmentId())) {
            throw new IllegalArgumentException("Enrollment token does not match tenant/environment");
        }

        Connector connector = connectorRepository.findById(meta.connectorId())
                .orElseGet(() -> new Connector(
                        meta.connectorId(),
                        token.getTenant(),
                        token.getEnvironment().getProject(),
                        token.getEnvironment(),
                        ConnectorStatus.PENDING_ENROLLMENT
                ));

        ConnectorCertificateAuthority.IssuedCertificate issued = certificateAuthority.issueCertificate(
                connector.getId(),
                token.getTenant().getId(),
                token.getEnvironment().getId(),
                request.keyAlgorithm(),
                request.publicKeyBase64()
        );

        connector.activateEnrollment(
                issued.sha256Fingerprint(),
                issued.expiresAt(),
                request.publicKeyBase64(),
                request.keyAlgorithm(),
                request.connectorVersion(),
                meta.protocolVersion()
        );
        connectorRepository.save(connector);

        token.markUsed(connector.getId(), now);
        tokenRepository.save(token);

        auditRepository.save(new ConnectorAuditEvent(
                UUID.randomUUID(),
                token.getTenant().getId(),
                connector.getId(),
                "CONNECTOR_ENROLLED",
                "Connector enrolled for environment " + token.getEnvironment().getId(),
                now
        ));

        return new PcpServerContracts.EnrollResponse(
                PcpServerContracts.VERSION,
                connector.getId(),
                token.getTenant().getId(),
                token.getEnvironment().getId(),
                issued.certificateChainPem(),
                issued.expiresAt(),
                signingKeyProvider.currentKeyId(),
                null
        );
    }

    @Transactional
    public PcpServerContracts.RenewCertificateResponse renewCertificate(
            ConnectorPrincipal principal,
            PcpServerContracts.RenewCertificateRequest request
    ) {
        Instant now = Instant.now(clock);
        Connector connector = connectorRepository.findById(principal.connectorId())
                .orElseThrow(() -> new IllegalArgumentException("Connector not found"));

        if (!principal.certificateFingerprint().equalsIgnoreCase(request.currentCertificateThumbprint())) {
            throw new IllegalArgumentException("Certificate thumbprint mismatch");
        }

        ConnectorCertificateAuthority.IssuedCertificate renewed = certificateAuthority.renewCertificate(
                connector.getId(),
                principal.certificateFingerprint(),
                request.publicKeyBase64()
        );

        connector.updateCertificate(
                renewed.sha256Fingerprint(),
                renewed.expiresAt(),
                request.publicKeyBase64()
        );
        connectorRepository.save(connector);

        auditRepository.save(new ConnectorAuditEvent(
                UUID.randomUUID(),
                principal.tenantId(),
                connector.getId(),
                "CERTIFICATE_RENEWED",
                "Connector certificate renewed",
                now
        ));

        return new PcpServerContracts.RenewCertificateResponse(
                PcpServerContracts.VERSION,
                renewed.certificateChainPem(),
                renewed.expiresAt()
        );
    }

    public static String sha256Hex(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to hash enrollment token", ex);
        }
    }
}
