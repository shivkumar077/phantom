package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.connector.Connector;
import io.phantom.controlplane.domain.connector.ConnectorRepository;
import io.phantom.controlplane.domain.connector.ConnectorStatus;
import io.phantom.controlplane.domain.environment.EnvironmentStatus;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.DigitalTwinAuthException;
import io.phantom.controlplane.integrations.pcp.security.ConnectorAuthenticationService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DigitalTwinAuthorizationServiceTest {

    @Mock
    private ConnectorRepository connectorRepository;

    private DigitalTwinAuthorizationService authService;
    private Tenant tenantA;
    private Tenant tenantB;
    private ExecutionEnvironment envA;
    private Connector connectorA;
    private X509Certificate certA;
    private String fingerprintA;

    @BeforeEach
    void setUp() throws Exception {
        authService = new DigitalTwinAuthorizationService(connectorRepository);
        tenantA = new Tenant(UUID.randomUUID(), "Tenant A", "tenant-a", TenantStatus.ACTIVE);
        tenantB = new Tenant(UUID.randomUUID(), "Tenant B", "tenant-b", TenantStatus.ACTIVE);
        Project projectA = new Project(UUID.randomUUID(), tenantA, "Proj A", "proj-a", null);
        envA = new ExecutionEnvironment(
                UUID.randomUUID(), tenantA, projectA, "prod", EnvironmentType.PRODUCTION, EnvironmentStatus.ACTIVE);

        certA = mock(X509Certificate.class);
        when(certA.getEncoded()).thenReturn("cert-a-bytes".getBytes());
        fingerprintA = ConnectorAuthenticationService.sha256Fingerprint(certA);

        connectorA = new Connector(
                UUID.randomUUID(), tenantA, projectA, envA, ConnectorStatus.PENDING_ENROLLMENT);
        connectorA.activateEnrollment(
                fingerprintA, Instant.now().plusSeconds(3600), "pub", "Ed25519", "1.0.0", "1");
    }

    @Test
    void failsClosedOnMissingAuthentication() {
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getAttribute(ConnectorAuthenticationService.X509_ATTRIBUTE)).thenReturn(null);

        assertThatThrownBy(() -> authService.authorize(req, tenantA.getId()))
                .isInstanceOf(DigitalTwinAuthException.class)
                .hasMessageContaining("Missing mTLS client certificate");
    }

    @Test
    void failsClosedOnMissingTenantHeader() {
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getAttribute(ConnectorAuthenticationService.X509_ATTRIBUTE))
                .thenReturn(new X509Certificate[]{certA});
        when(connectorRepository.findByCertificateFingerprint(fingerprintA))
                .thenReturn(Optional.of(connectorA));

        assertThatThrownBy(() -> authService.authorize(req, null))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Missing tenant authorization header");
    }

    @Test
    void failsClosedOnUnauthorizedTenantHeader() {
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getAttribute(ConnectorAuthenticationService.X509_ATTRIBUTE))
                .thenReturn(new X509Certificate[]{certA});
        when(connectorRepository.findByCertificateFingerprint(fingerprintA))
                .thenReturn(Optional.of(connectorA));

        assertThatThrownBy(() -> authService.authorize(req, tenantB.getId()))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("not authorized for tenant");
    }

    @Test
    void authorizesMatchingAuthenticatedTenantAndEnvironment() {
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getAttribute(ConnectorAuthenticationService.X509_ATTRIBUTE))
                .thenReturn(new X509Certificate[]{certA});
        when(connectorRepository.findByCertificateFingerprint(fingerprintA))
                .thenReturn(Optional.of(connectorA));

        AuthorizedTenantContext ctx = authService.authorize(req, tenantA.getId());
        assertThat(ctx.tenantId()).isEqualTo(tenantA.getId());
        assertThat(ctx.environmentId()).isEqualTo(envA.getId());
        assertThat(ctx.connectorId()).isEqualTo(connectorA.getId());
    }
}
