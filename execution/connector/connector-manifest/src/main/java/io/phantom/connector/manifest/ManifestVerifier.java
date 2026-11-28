package io.phantom.connector.manifest;

import io.phantom.connector.protocol.PcpProtocol;
import io.phantom.connector.security.CanonicalJsonSerializer;
import io.phantom.connector.security.Ed25519SignatureVerifier;
import io.phantom.connector.security.TrustedPublicKeyProvider;

import java.security.PublicKey;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Verifies signed execution manifests before they can ever reach execution coordination.
 */
public final class ManifestVerifier {

    private static final Pattern COMMIT_SHA_PATTERN = Pattern.compile("^[0-9a-f]{40}([0-9a-f]{24})?$");
    private static final Pattern IMAGE_DIGEST_PATTERN = Pattern.compile("^sha256:[0-9a-f]{64}$");

    private final CanonicalJsonSerializer canonicalSerializer;
    private final Ed25519SignatureVerifier signatureVerifier;
    private final TrustedPublicKeyProvider publicKeyProvider;
    private final ManifestPolicyValidator policyValidator;
    private final ReplayProtectionCache replayProtectionCache;
    private final Clock clock;

    public ManifestVerifier(
            CanonicalJsonSerializer canonicalSerializer,
            Ed25519SignatureVerifier signatureVerifier,
            TrustedPublicKeyProvider publicKeyProvider,
            ManifestPolicyValidator policyValidator,
            ReplayProtectionCache replayProtectionCache,
            Clock clock
    ) {
        this.canonicalSerializer = Objects.requireNonNull(canonicalSerializer);
        this.signatureVerifier = Objects.requireNonNull(signatureVerifier);
        this.publicKeyProvider = Objects.requireNonNull(publicKeyProvider);
        this.policyValidator = Objects.requireNonNull(policyValidator);
        this.replayProtectionCache = Objects.requireNonNull(replayProtectionCache);
        this.clock = Objects.requireNonNull(clock);
    }

    public ExecutionManifestPayload verify(SignedExecutionManifest manifest) {
        if (manifest == null || manifest.payload() == null) {
            throw new ManifestVerificationException("Manifest and payload must not be null");
        }
        ExecutionManifestPayload payload = manifest.payload();
        validateStructure(payload);

        Instant now = Instant.now(clock);
        if (!payload.expiresAt().isAfter(now)) {
            throw new ManifestVerificationException("Manifest has expired");
        }
        if (payload.issuedAt().isAfter(now.plusSeconds(60))) {
            throw new ManifestVerificationException("Manifest issuedAt is in the future");
        }

        PublicKey publicKey = publicKeyProvider.findPublicKey(manifest.keyId())
                .orElseThrow(() -> new ManifestVerificationException(
                        "Untrusted or unknown signing keyId: " + manifest.keyId()));

        byte[] canonicalBytes = canonicalSerializer.toCanonicalBytes(payload);
        if (!signatureVerifier.verify(canonicalBytes, manifest.signatureBase64(), publicKey)) {
            throw new ManifestVerificationException("Invalid Ed25519 manifest signature");
        }

        policyValidator.validate(payload);

        if (!replayProtectionCache.registerIfNew(payload.jobId(), payload.nonce(), payload.expiresAt())) {
            throw new ManifestVerificationException("Replay detected for jobId/nonce");
        }

        return payload;
    }

    private void validateStructure(ExecutionManifestPayload payload) {
        if (!PcpProtocol.VERSION.equals(payload.protocolVersion())) {
            throw new ManifestVerificationException(
                    "Unsupported protocolVersion: " + payload.protocolVersion());
        }
        if (payload.jobId() == null || payload.tenantId() == null || payload.environmentId() == null) {
            throw new ManifestVerificationException("jobId, tenantId, and environmentId are required");
        }
        if (payload.issuedAt() == null || payload.expiresAt() == null) {
            throw new ManifestVerificationException("issuedAt and expiresAt are required");
        }
        if (payload.nonce() == null || payload.nonce().isBlank()) {
            throw new ManifestVerificationException("nonce is required");
        }
        if (payload.repositoryId() == null || payload.repositoryId().isBlank()) {
            throw new ManifestVerificationException("repositoryId is required");
        }
        if (payload.commitSha() == null || !COMMIT_SHA_PATTERN.matcher(payload.commitSha()).matches()) {
            throw new ManifestVerificationException("Invalid commitSha format");
        }
        if (payload.runnerImageDigest() == null
                || !IMAGE_DIGEST_PATTERN.matcher(payload.runnerImageDigest()).matches()) {
            throw new ManifestVerificationException("Invalid or missing runnerImageDigest");
        }
        if (payload.networkPolicyProfile() == null || payload.networkPolicyProfile().isBlank()) {
            throw new ManifestVerificationException("networkPolicyProfile is required");
        }
    }
}
