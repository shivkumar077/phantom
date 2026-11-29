package io.phantom.controlplane.domain.connector;

import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Registered customer-side PHANTOM connector bound to a tenant and execution environment.
 * Private keys are never stored here.
 */
@Entity
@Table(name = "connectors")
public class Connector {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, updatable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id")
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "environment_id", nullable = false, updatable = false)
    private ExecutionEnvironment environment;

    @Column(name = "certificate_fingerprint", unique = true, length = 128)
    private String certificateFingerprint;

    @Column(name = "certificate_expires_at")
    private Instant certificateExpiresAt;

    @Column(name = "public_key_base64")
    private String publicKeyBase64;

    @Column(name = "key_algorithm", length = 32)
    private String keyAlgorithm;

    @Column(name = "connector_version", length = 64)
    private String connectorVersion;

    @Column(name = "protocol_version", length = 32)
    private String protocolVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ConnectorStatus status;

    @Column(name = "capabilities")
    private String capabilities;

    @Column(name = "last_heartbeat_at")
    private Instant lastHeartbeatAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Connector() {
    }

    public Connector(
            UUID id,
            Tenant tenant,
            Project project,
            ExecutionEnvironment environment,
            ConnectorStatus status
    ) {
        this.id = Objects.requireNonNull(id);
        this.tenant = Objects.requireNonNull(tenant);
        this.project = project;
        this.environment = Objects.requireNonNull(environment);
        this.status = Objects.requireNonNull(status);
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public Tenant getTenant() {
        return tenant;
    }

    public Project getProject() {
        return project;
    }

    public ExecutionEnvironment getEnvironment() {
        return environment;
    }

    public String getCertificateFingerprint() {
        return certificateFingerprint;
    }

    public Instant getCertificateExpiresAt() {
        return certificateExpiresAt;
    }

    public String getPublicKeyBase64() {
        return publicKeyBase64;
    }

    public String getKeyAlgorithm() {
        return keyAlgorithm;
    }

    public String getConnectorVersion() {
        return connectorVersion;
    }

    public String getProtocolVersion() {
        return protocolVersion;
    }

    public ConnectorStatus getStatus() {
        return status;
    }

    public String getCapabilities() {
        return capabilities;
    }

    public Instant getLastHeartbeatAt() {
        return lastHeartbeatAt;
    }

    public void activateEnrollment(
            String certificateFingerprint,
            Instant certificateExpiresAt,
            String publicKeyBase64,
            String keyAlgorithm,
            String connectorVersion,
            String protocolVersion
    ) {
        this.certificateFingerprint = Objects.requireNonNull(certificateFingerprint);
        this.certificateExpiresAt = Objects.requireNonNull(certificateExpiresAt);
        this.publicKeyBase64 = Objects.requireNonNull(publicKeyBase64);
        this.keyAlgorithm = Objects.requireNonNull(keyAlgorithm);
        this.connectorVersion = connectorVersion;
        this.protocolVersion = protocolVersion;
        this.status = ConnectorStatus.ACTIVE;
    }

    public void recordHeartbeat(
            String connectorVersion,
            String protocolVersion,
            String capabilities,
            boolean healthy,
            Instant now
    ) {
        this.connectorVersion = connectorVersion;
        this.protocolVersion = protocolVersion;
        this.capabilities = capabilities;
        this.lastHeartbeatAt = now;
        if (this.status != ConnectorStatus.REVOKED && this.status != ConnectorStatus.QUARANTINED) {
            this.status = healthy ? ConnectorStatus.ACTIVE : ConnectorStatus.DEGRADED;
        }
    }

    public void updateCertificate(String fingerprint, Instant expiresAt, String publicKeyBase64) {
        this.certificateFingerprint = Objects.requireNonNull(fingerprint);
        this.certificateExpiresAt = Objects.requireNonNull(expiresAt);
        this.publicKeyBase64 = Objects.requireNonNull(publicKeyBase64);
    }

    public void updateStatus(ConnectorStatus status) {
        this.status = Objects.requireNonNull(status);
    }
}
