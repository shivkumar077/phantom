package io.phantom.controlplane.domain.identity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Maps an external OIDC (issuer, subject) pair to a canonical {@link PhantomUser}.
 * Users are never identified by email alone.
 */
@Entity
@Table(name = "external_identities")
public class ExternalIdentity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private PhantomUser user;

    @Column(name = "issuer", nullable = false, updatable = false, length = 512)
    private String issuer;

    @Column(name = "subject", nullable = false, updatable = false, length = 255)
    private String subject;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ExternalIdentity() {
    }

    public ExternalIdentity(UUID id, PhantomUser user, String issuer, String subject) {
        this.id = Objects.requireNonNull(id);
        this.user = Objects.requireNonNull(user);
        this.issuer = Objects.requireNonNull(issuer);
        this.subject = Objects.requireNonNull(subject);
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public UUID getId() { return id; }
    public PhantomUser getUser() { return user; }
    public String getIssuer() { return issuer; }
    public String getSubject() { return subject; }
}
