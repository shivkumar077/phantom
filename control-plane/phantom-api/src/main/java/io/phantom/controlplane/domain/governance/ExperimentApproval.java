package io.phantom.controlplane.domain.governance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "experiment_approvals")
public class ExperimentApproval {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "experiment_id", nullable = false, updatable = false)
    private UUID experimentId;

    @Column(name = "experiment_version", nullable = false, updatable = false)
    private long experimentVersion;

    @Column(name = "approver_identity", nullable = false, updatable = false, length = 160)
    private String approverIdentity;

    @Column(name = "decision", nullable = false, updatable = false, length = 32)
    private String decision;

    @Column(name = "comments", updatable = false, columnDefinition = "TEXT")
    private String comments;

    @Column(name = "approval_scope", nullable = false, updatable = false, length = 64)
    private String approvalScope;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "revoked", nullable = false)
    private boolean revoked = false;

    @Column(name = "revoked_by", length = 160)
    private String revokedBy;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revocation_reason", length = 255)
    private String revocationReason;

    @Column(name = "decided_at", nullable = false, updatable = false)
    private Instant decidedAt;

    protected ExperimentApproval() {
    }

    public ExperimentApproval(
            UUID id,
            UUID tenantId,
            UUID experimentId,
            long experimentVersion,
            String approverIdentity,
            String decision,
            String comments,
            String approvalScope,
            Instant expiresAt,
            Instant decidedAt
    ) {
        this.id = Objects.requireNonNull(id);
        this.tenantId = Objects.requireNonNull(tenantId);
        this.experimentId = Objects.requireNonNull(experimentId);
        this.experimentVersion = experimentVersion;
        this.approverIdentity = Objects.requireNonNull(approverIdentity);
        this.decision = Objects.requireNonNull(decision);
        this.comments = comments;
        this.approvalScope = Objects.requireNonNull(approvalScope);
        this.expiresAt = Objects.requireNonNull(expiresAt);
        this.decidedAt = Objects.requireNonNull(decidedAt);
    }

    public boolean isValidAt(Instant now) {
        return "APPROVED".equals(decision) && !revoked && expiresAt.isAfter(now);
    }

    public void revoke(String revokedBy, String reason, Instant revokedAt) {
        if (this.revoked) {
            throw new IllegalStateException("Approval " + id + " is already revoked");
        }
        this.revoked = true;
        this.revokedBy = Objects.requireNonNull(revokedBy);
        this.revocationReason = reason;
        this.revokedAt = Objects.requireNonNull(revokedAt);
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getExperimentId() { return experimentId; }
    public long getExperimentVersion() { return experimentVersion; }
    public String getApproverIdentity() { return approverIdentity; }
    public String getDecision() { return decision; }
    public String getComments() { return comments; }
    public String getApprovalScope() { return approvalScope; }
    public Instant getExpiresAt() { return expiresAt; }
    public boolean isRevoked() { return revoked; }
    public String getRevokedBy() { return revokedBy; }
    public Instant getRevokedAt() { return revokedAt; }
    public String getRevocationReason() { return revocationReason; }
    public Instant getDecidedAt() { return decidedAt; }
}
