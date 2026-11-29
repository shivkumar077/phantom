package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.connector.Connector;
import io.phantom.controlplane.domain.connector.ConnectorRepository;
import io.phantom.controlplane.domain.connector.ConnectorStatus;
import io.phantom.controlplane.domain.identity.HumanIdentityService;
import io.phantom.controlplane.domain.identity.HumanPrincipal;
import io.phantom.controlplane.integrations.pcp.security.ConnectorAuthenticationService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;

import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateNotYetValidException;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.Objects;
import java.util.UUID;

/**
 * Enforces fail-closed authentication and tenant/environment authorization for Digital Twin APIs
 * using the platform's existing mTLS X.509 connector identity infrastructure.
 *
 * <p>Note: PHANTOM does not yet include an end-user OIDC/JWT or tenant-membership subsystem.
 * Therefore, {@code X-Phantom-Tenant-Id} is treated strictly as a tenant-selection input that
 * must match the cryptographically authenticated {@link Connector} principal.
 */
@Service
public class DigitalTwinAuthorizationService {

    private final ConnectorRepository connectorRepository;
    private final HumanIdentityService humanIdentityService;
    private final Clock clock;

    public DigitalTwinAuthorizationService(ConnectorRepository connectorRepository) {
        this(connectorRepository, null, Clock.systemUTC());
    }

    @Autowired
    public DigitalTwinAuthorizationService(
            ConnectorRepository connectorRepository,
            HumanIdentityService humanIdentityService
    ) {
        this(connectorRepository, humanIdentityService, Clock.systemUTC());
    }

    DigitalTwinAuthorizationService(
            ConnectorRepository connectorRepository,
            HumanIdentityService humanIdentityService,
            Clock clock
    ) {
        this.connectorRepository = connectorRepository;
        this.humanIdentityService = humanIdentityService;
        this.clock = clock;
    }

    /**
     * Unified authorization supporting both OIDC JWT human callers (via {@link HumanIdentityService}
     * and RBAC permissions) and mTLS X.509 connector callers.
     */
    public AuthorizedTenantContext authorize(
            HttpServletRequest request,
            Authentication authentication,
            UUID claimedTenantId,
            String requiredPermission,
            String targetResource
    ) {
        if (authentication instanceof JwtAuthenticationToken) {
            if (humanIdentityService == null) {
                throw new DigitalTwinAuthException("Human identity service is not configured");
            }
            if (claimedTenantId == null) {
                throw new SecurityException("Missing tenant authorization header: " + DigitalTwinController.TENANT_HEADER);
            }
            HumanPrincipal principal = humanIdentityService.authorizeTenantAction(
                    authentication, claimedTenantId, requiredPermission, targetResource);
            return AuthorizedTenantContext.forHuman(principal.tenantId(), principal.userId(), null);
        }
        return authorize(request, claimedTenantId);
    }

    /**
     * Authenticates the caller via mTLS X.509 client certificate and verifies authorization
     * for the requested {@code claimedTenantId}. Fails closed on any missing or mismatched context.
     */
    public AuthorizedTenantContext authorize(HttpServletRequest request, UUID claimedTenantId) {
        X509Certificate[] certs = (X509Certificate[]) request.getAttribute(
                ConnectorAuthenticationService.X509_ATTRIBUTE);
        if (certs == null || certs.length == 0) {
            throw new DigitalTwinAuthException("Missing mTLS client certificate authentication");
        }

        X509Certificate clientCert = certs[0];
        Instant now = Instant.now(clock);
        try {
            clientCert.checkValidity(Date.from(now));
        } catch (CertificateExpiredException | CertificateNotYetValidException ex) {
            throw new DigitalTwinAuthException("Client certificate is expired or not yet valid");
        }

        String fingerprint = ConnectorAuthenticationService.sha256Fingerprint(clientCert);
        Connector connector = connectorRepository.findByCertificateFingerprint(fingerprint)
                .orElseThrow(() -> new DigitalTwinAuthException("Unregistered client certificate"));

        if (connector.getStatus() == ConnectorStatus.REVOKED
                || connector.getStatus() == ConnectorStatus.QUARANTINED
                || connector.getStatus() == ConnectorStatus.PENDING_ENROLLMENT) {
            throw new DigitalTwinAuthException(
                    "Connector status does not permit Digital Twin access: " + connector.getStatus());
        }
        if (connector.getCertificateExpiresAt() != null
                && !connector.getCertificateExpiresAt().isAfter(now)) {
            throw new DigitalTwinAuthException("Registered connector certificate has expired");
        }

        if (claimedTenantId == null) {
            throw new SecurityException("Missing tenant authorization header: " + DigitalTwinController.TENANT_HEADER);
        }
        if (!Objects.equals(connector.getTenant().getId(), claimedTenantId)) {
            throw new SecurityException(
                    "Authenticated principal is not authorized for tenant " + claimedTenantId);
        }

        return new AuthorizedTenantContext(
                connector.getTenant().getId(),
                connector.getEnvironment().getId(),
                connector.getId()
        );
    }

    /**
     * Verified tenant and environment authorization context derived from either mTLS connector
     * authentication or OIDC JWT human authentication.
     */
    public record AuthorizedTenantContext(
            UUID tenantId,
            UUID environmentId,
            UUID connectorId,
            UUID actorUserId
    ) {
        public AuthorizedTenantContext {
            Objects.requireNonNull(tenantId, "tenantId must not be null");
        }

        public AuthorizedTenantContext(UUID tenantId, UUID environmentId, UUID connectorId) {
            this(tenantId, environmentId, connectorId, null);
            Objects.requireNonNull(environmentId, "environmentId must not be null");
            Objects.requireNonNull(connectorId, "connectorId must not be null");
        }

        public static AuthorizedTenantContext forHuman(UUID tenantId, UUID actorUserId, UUID scopedEnvironmentId) {
            Objects.requireNonNull(actorUserId, "actorUserId must not be null");
            return new AuthorizedTenantContext(tenantId, scopedEnvironmentId, null, actorUserId);
        }

        public boolean isHuman() {
            return actorUserId != null;
        }

        public String actorIdentity() {
            return isHuman() ? "user:" + actorUserId : "connector:" + connectorId;
        }

        public void requireEnvironmentAccess(UUID targetEnvironmentId) {
            if (environmentId != null && !Objects.equals(environmentId, targetEnvironmentId)) {
                throw new SecurityException(
                        "Authenticated principal is not authorized for environment " + targetEnvironmentId);
            }
        }
    }

    public static class DigitalTwinAuthException extends RuntimeException {
        public DigitalTwinAuthException(String message) {
            super(message);
        }
    }
}
