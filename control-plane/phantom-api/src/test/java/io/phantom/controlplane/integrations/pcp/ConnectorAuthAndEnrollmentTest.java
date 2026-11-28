package io.phantom.controlplane.integrations.pcp;

import io.phantom.controlplane.domain.connector.Connector;
import io.phantom.controlplane.domain.connector.ConnectorAuditEventRepository;
import io.phantom.controlplane.domain.connector.ConnectorEnrollmentToken;
import io.phantom.controlplane.domain.connector.ConnectorEnrollmentTokenRepository;
import io.phantom.controlplane.domain.connector.ConnectorRepository;
import io.phantom.controlplane.domain.connector.ConnectorStatus;
import io.phantom.controlplane.domain.environment.EnvironmentStatus;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import io.phantom.controlplane.integrations.pcp.config.PcpProperties;
import io.phantom.controlplane.integrations.pcp.security.ConnectorAuthenticationService;
import io.phantom.controlplane.integrations.pcp.security.ConnectorCertificateAuthority;
import io.phantom.controlplane.integrations.pcp.security.ConnectorPrincipal;
import io.phantom.controlplane.integrations.pcp.service.ConnectorEnrollmentService;
import io.phantom.controlplane.integrations.pcp.service.ConnectorHeartbeatService;
import io.phantom.controlplane.integrations.pcp.signing.ManifestSigningKeyProvider;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts;
import org.junit.jupiter.api.Test;

import java.security.cert.CertificateExpiredException;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ConnectorAuthAndEnrollmentTest {

    @Test
    void authenticatesValidCertificateAndRejectsExpiredRevokedOrCrossTenant() throws Exception {
        ConnectorRepository repo = mock(ConnectorRepository.class);
        ConnectorAuthenticationService authService = new ConnectorAuthenticationService(repo);

        UUID tenantId = UUID.randomUUID();
        UUID envId = UUID.randomUUID();
        UUID connectorId = UUID.randomUUID();
        Tenant tenant = new Tenant(tenantId, "Acme", "acme", TenantStatus.ACTIVE);
        Project project = new Project(UUID.randomUUID(), tenant, "Core", "core", null);
        ExecutionEnvironment env = new ExecutionEnvironment(
                envId, tenant, project, "staging", EnvironmentType.STAGING, EnvironmentStatus.ACTIVE);

        X509Certificate validCert = mock(X509Certificate.class);
        when(validCert.getEncoded()).thenReturn(new byte[]{1, 2, 3, 4});
        String fp = ConnectorAuthenticationService.sha256Fingerprint(validCert);

        Connector active = new Connector(connectorId, tenant, project, env, ConnectorStatus.ACTIVE);
        active.activateEnrollment(fp, Instant.now().plusSeconds(3600), "pub", "Ed25519", "0.1.0", "pcp/v1");
        when(repo.findByCertificateFingerprint(fp)).thenReturn(Optional.of(active));

        ConnectorPrincipal principal = authService.authenticateCertificate(validCert, connectorId, tenantId, envId);
        assertThat(principal.connectorId()).isEqualTo(connectorId);

        // Cross-tenant rejection
        assertThatThrownBy(() -> authService.authenticateCertificate(
                validCert, connectorId, UUID.randomUUID(), envId))
                .isInstanceOf(ConnectorAuthenticationService.ConnectorAuthException.class)
                .hasMessageContaining("does not match");

        // Revoked certificate rejection
        active.updateStatus(ConnectorStatus.REVOKED);
        assertThatThrownBy(() -> authService.authenticateCertificate(validCert, connectorId, tenantId, envId))
                .isInstanceOf(ConnectorAuthenticationService.ConnectorAuthException.class)
                .hasMessageContaining("REVOKED");

        // Expired certificate rejection
        X509Certificate expiredCert = mock(X509Certificate.class);
        doThrow(new CertificateExpiredException("expired")).when(expiredCert).checkValidity(any(Date.class));
        assertThatThrownBy(() -> authService.authenticateCertificate(expiredCert, connectorId, tenantId, envId))
                .isInstanceOf(ConnectorAuthenticationService.ConnectorAuthException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void enforcesSingleUseEnrollmentTokenAndHeartbeatTransitions() {
        ConnectorEnrollmentTokenRepository tokenRepo = mock(ConnectorEnrollmentTokenRepository.class);
        ConnectorRepository connectorRepo = mock(ConnectorRepository.class);
        ConnectorAuditEventRepository auditRepo = mock(ConnectorAuditEventRepository.class);
        ConnectorCertificateAuthority ca = mock(ConnectorCertificateAuthority.class);
        ManifestSigningKeyProvider keyProvider = mock(ManifestSigningKeyProvider.class);
        when(keyProvider.currentKeyId()).thenReturn("key-1");

        UUID tenantId = UUID.randomUUID();
        UUID envId = UUID.randomUUID();
        UUID connectorId = UUID.randomUUID();
        Tenant tenant = new Tenant(tenantId, "Acme", "acme", TenantStatus.ACTIVE);
        Project project = new Project(UUID.randomUUID(), tenant, "Core", "core", null);
        ExecutionEnvironment env = new ExecutionEnvironment(
                envId, tenant, project, "staging", EnvironmentType.STAGING, EnvironmentStatus.ACTIVE);

        String rawToken = "one-time-enroll-secret";
        String hash = ConnectorEnrollmentService.sha256Hex(rawToken);
        ConnectorEnrollmentToken token = new ConnectorEnrollmentToken(
                UUID.randomUUID(), tenant, env, hash, Instant.now().plusSeconds(300), Instant.now());

        when(tokenRepo.findByTokenHashForUpdate(hash)).thenReturn(Optional.of(token));
        when(connectorRepo.findById(connectorId)).thenReturn(Optional.empty());
        when(ca.issueCertificate(connectorId, tenantId, envId, "Ed25519", "pubBase64"))
                .thenReturn(new ConnectorCertificateAuthority.IssuedCertificate(
                        "PEM", "fp-123", Instant.now().plusSeconds(86400)));

        ConnectorEnrollmentService enrollmentService = new ConnectorEnrollmentService(
                tokenRepo, connectorRepo, auditRepo, ca, keyProvider);

        var req = new PcpServerContracts.EnrollRequest(
                new PcpServerContracts.RequestMetadata(
                        "pcp/v1", UUID.randomUUID(), connectorId, tenantId, envId, Instant.now(), "corr-1"),
                rawToken, "Ed25519", "pubBase64", "0.1.0");

        var res = enrollmentService.enroll(req);
        assertThat(res.connectorId()).isEqualTo(connectorId);

        // Second use of same single-use token must fail
        assertThatThrownBy(() -> enrollmentService.enroll(req))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already used");

        // Heartbeat staleness transitions
        PcpProperties props = new PcpProperties(
                "k", null, Duration.ofMinutes(5), Duration.ofMinutes(15),
                Duration.ofMinutes(2), Duration.ofMinutes(5), 100, 65536, null);
        ConnectorHeartbeatService hbService = new ConnectorHeartbeatService(connectorRepo, props);
        Connector c = new Connector(connectorId, tenant, project, env, ConnectorStatus.ACTIVE);
        c.recordHeartbeat("0.1.0", "pcp/v1", "PCP_V1", true, Instant.now().minus(Duration.ofMinutes(6)));
        assertThat(hbService.evaluateStaleness(c)).isEqualTo(ConnectorStatus.DISCONNECTED);
    }
}
