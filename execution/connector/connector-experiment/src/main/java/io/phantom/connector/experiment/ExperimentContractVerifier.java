package io.phantom.connector.experiment;

import io.phantom.connector.manifest.ReplayProtectionCache;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentContractPayload;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentExecutionProfile;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentResourceLimits;
import io.phantom.connector.protocol.ExperimentExecutionContracts.SignedExperimentExecutionContract;
import io.phantom.connector.protocol.PcpProtocol;
import io.phantom.connector.security.CanonicalJsonSerializer;
import io.phantom.connector.security.Ed25519SignatureVerifier;
import io.phantom.connector.security.TrustedPublicKeyProvider;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Fail-closed cryptographic and structural verifier for signed experiment execution contracts.
 */
public final class ExperimentContractVerifier {

    public static final int HARD_MAX_DURATION_SECONDS = 300;
    public static final int HARD_MAX_CPU_MILLICORES = 1000;
    public static final int HARD_MAX_MEMORY_MB = 1024;

    private static final Pattern IMAGE_DIGEST_PATTERN = Pattern.compile("^sha256:[0-9a-f]{64}$");
    private static final Set<String> SUPPORTED_SCENARIO_TYPES = Set.of(
            "POD_FAILURE",
            "NODE_FAILURE",
            "DATABASE_UNAVAILABLE",
            "SERVICE_UNAVAILABLE",
            "NETWORK_PARTITION",
            "INCREASED_LATENCY",
            "STORAGE_UNAVAILABLE"
    );

    private final UUID expectedTenantId;
    private final UUID expectedEnvironmentId;
    private final CanonicalJsonSerializer canonicalSerializer;
    private final Ed25519SignatureVerifier signatureVerifier;
    private final TrustedPublicKeyProvider publicKeyProvider;
    private final ReplayProtectionCache replayProtectionCache;
    private final Clock clock;

    public ExperimentContractVerifier(
            UUID expectedTenantId,
            UUID expectedEnvironmentId,
            CanonicalJsonSerializer canonicalSerializer,
            Ed25519SignatureVerifier signatureVerifier,
            TrustedPublicKeyProvider publicKeyProvider,
            ReplayProtectionCache replayProtectionCache,
            Clock clock
    ) {
        this.expectedTenantId = Objects.requireNonNull(expectedTenantId);
        this.expectedEnvironmentId = Objects.requireNonNull(expectedEnvironmentId);
        this.canonicalSerializer = Objects.requireNonNull(canonicalSerializer);
        this.signatureVerifier = Objects.requireNonNull(signatureVerifier);
        this.publicKeyProvider = Objects.requireNonNull(publicKeyProvider);
        this.replayProtectionCache = Objects.requireNonNull(replayProtectionCache);
        this.clock = Objects.requireNonNull(clock);
    }

    public ExperimentContractPayload verify(SignedExperimentExecutionContract contract) {
        if (contract == null || contract.payload() == null) {
            throw new ExperimentContractVerificationException("Contract and payload must not be null");
        }
        ExperimentContractPayload payload = contract.payload();
        validateStructureAndBounds(payload);

        Instant now = Instant.now(clock);
        if (!payload.expiresAt().isAfter(now)) {
            throw new ExperimentContractVerificationException("Execution contract has expired");
        }
        if (payload.issuedAt().isAfter(now.plusSeconds(60))) {
            throw new ExperimentContractVerificationException("Execution contract issuedAt is in the future");
        }

        if (!Objects.equals(expectedTenantId, payload.tenantId())) {
            throw new ExperimentContractVerificationException("Tenant ID mismatch against connector binding");
        }
        if (!Objects.equals(expectedEnvironmentId, payload.environmentId())) {
            throw new ExperimentContractVerificationException("Environment ID mismatch against connector binding");
        }
        if ("PRODUCTION".equalsIgnoreCase(payload.environmentType())) {
            throw new ExperimentContractVerificationException("Production execution contracts are prohibited");
        }

        PublicKey publicKey = publicKeyProvider.findPublicKey(contract.keyId())
                .orElseThrow(() -> new ExperimentContractVerificationException(
                        "Untrusted or rotated-out signing keyId: " + contract.keyId()));

        String expectedDigest = computePayloadDigest(canonicalSerializer, payload);
        if (!expectedDigest.equalsIgnoreCase(payload.contractDigest())) {
            throw new ExperimentContractVerificationException("Contract digest verification failed");
        }

        byte[] canonicalBytes = canonicalSerializer.toCanonicalBytes(payload);
        if (!signatureVerifier.verify(canonicalBytes, contract.signatureBase64(), publicKey)) {
            throw new ExperimentContractVerificationException("Invalid Ed25519 contract signature");
        }

        if (!replayProtectionCache.registerIfNew(payload.contractId(), payload.nonce(), payload.expiresAt())) {
            throw new ExperimentContractVerificationException("Replayed contractId/nonce detected");
        }

        return payload;
    }

    public static String computePayloadDigest(
            CanonicalJsonSerializer serializer,
            ExperimentContractPayload payload
    ) {
        ExperimentContractPayload normalized = new ExperimentContractPayload(
                payload.protocolVersion(),
                payload.contractId(),
                payload.tenantId(),
                payload.environmentId(),
                payload.environmentType(),
                payload.experimentId(),
                payload.experimentVersion(),
                payload.targetNodeId(),
                payload.targetScope(),
                payload.scenarioType(),
                payload.executionProfile(),
                payload.resourceLimits(),
                payload.approvalIds(),
                payload.policyId(),
                payload.policyVersion(),
                payload.snapshotId(),
                payload.snapshotVersion(),
                payload.runnerImageDigest(),
                payload.networkPolicyProfile(),
                payload.parameters(),
                payload.abortConditions(),
                payload.issuedAt(),
                payload.expiresAt(),
                payload.nonce(),
                ""
        );
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(serializer.toCanonicalBytes(normalized));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static void validateStructureAndBounds(ExperimentContractPayload p) {
        if (!PcpProtocol.VERSION.equals(p.protocolVersion())) {
            throw new ExperimentContractVerificationException("Unsupported protocolVersion: " + p.protocolVersion());
        }
        if (p.contractId() == null || p.tenantId() == null || p.environmentId() == null
                || p.experimentId() == null || p.targetNodeId() == null) {
            throw new ExperimentContractVerificationException("Required identity fields are missing");
        }
        if (p.experimentVersion() <= 0 || p.policyId() == null || p.policyVersion() <= 0 || p.snapshotId() == null) {
            throw new ExperimentContractVerificationException("Invalid version, policy, or snapshot reference");
        }
        if (p.approvalIds() == null || p.approvalIds().isEmpty()) {
            throw new ExperimentContractVerificationException("At least one approval reference is required");
        }
        if (p.issuedAt() == null || p.expiresAt() == null || p.nonce() == null || p.nonce().isBlank()) {
            throw new ExperimentContractVerificationException("Timestamps and nonce are required");
        }
        if (p.contractDigest() == null || p.contractDigest().isBlank()) {
            throw new ExperimentContractVerificationException("contractDigest is required");
        }
        if (p.targetScope() == null || p.targetScope().isBlank()) {
            throw new ExperimentContractVerificationException("targetScope is required");
        }
        if (p.scenarioType() == null || !SUPPORTED_SCENARIO_TYPES.contains(p.scenarioType())) {
            throw new ExperimentContractVerificationException("Unsupported scenarioType: " + p.scenarioType());
        }
        if (p.executionProfile() != ExperimentExecutionProfile.DRY_RUN
                && p.executionProfile() != ExperimentExecutionProfile.SANDBOX_VALIDATION) {
            throw new ExperimentContractVerificationException("Unsupported executionProfile: " + p.executionProfile());
        }
        ExperimentResourceLimits limits = p.resourceLimits();
        if (limits == null
                || limits.maxDurationSeconds() <= 0 || limits.maxDurationSeconds() > HARD_MAX_DURATION_SECONDS
                || limits.maxCpuMillicores() <= 0 || limits.maxCpuMillicores() > HARD_MAX_CPU_MILLICORES
                || limits.maxMemoryMb() <= 0 || limits.maxMemoryMb() > HARD_MAX_MEMORY_MB) {
            throw new ExperimentContractVerificationException("Resource limits are missing or exceed hard bounds");
        }
        if (p.executionProfile() == ExperimentExecutionProfile.SANDBOX_VALIDATION) {
            if (p.runnerImageDigest() == null
                    || !IMAGE_DIGEST_PATTERN.matcher(p.runnerImageDigest().trim()).matches()) {
                throw new ExperimentContractVerificationException(
                        "SANDBOX_VALIDATION requires immutable sha256 runnerImageDigest");
            }
        }
        if (p.networkPolicyProfile() == null || p.networkPolicyProfile().isBlank()) {
            throw new ExperimentContractVerificationException("networkPolicyProfile is required");
        }
        // Reject any arbitrary shell command parameter injection
        if (p.parameters() != null) {
            for (String key : p.parameters().keySet()) {
                String lower = key.toLowerCase();
                if (lower.contains("shell") || lower.contains("command") || lower.equals("cmd") || lower.equals("script")) {
                    throw new ExperimentContractVerificationException(
                            "Arbitrary command/shell parameters are prohibited: " + key);
                }
            }
        }
    }
}
