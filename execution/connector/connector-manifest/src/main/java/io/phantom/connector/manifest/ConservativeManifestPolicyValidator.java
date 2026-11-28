package io.phantom.connector.manifest;

import java.util.Objects;

/**
 * Default local policy validator enforcing allowlisted profiles, conservative resource caps,
 * approved network policies, and approved runner image digests.
 */
public final class ConservativeManifestPolicyValidator implements ManifestPolicyValidator {

    private final ExecutionPolicy policy;

    public ConservativeManifestPolicyValidator(ExecutionPolicy policy) {
        this.policy = Objects.requireNonNull(policy, "policy must not be null");
    }

    @Override
    public void validate(ExecutionManifestPayload payload) {
        ExecutionProfile profile;
        try {
            profile = ExecutionProfile.valueOf(payload.executionProfile());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new ManifestVerificationException(
                    "Unsupported execution profile: " + payload.executionProfile());
        }

        if (!policy.allowedProfiles().contains(profile)) {
            throw new ManifestVerificationException(
                    "Execution profile is not permitted by local policy: " + profile);
        }

        ResourceLimits limits = payload.resourceLimits();
        if (limits == null) {
            throw new ManifestVerificationException("resourceLimits must not be null");
        }
        if (limits.cpuMillicores() <= 0 || limits.cpuMillicores() > policy.maxCpuMillicores()) {
            throw new ManifestVerificationException(
                    "CPU limit exceeds local policy maximum (" + policy.maxCpuMillicores() + "m)");
        }
        if (limits.memoryMb() <= 0 || limits.memoryMb() > policy.maxMemoryMb()) {
            throw new ManifestVerificationException(
                    "Memory limit exceeds local policy maximum (" + policy.maxMemoryMb() + "MB)");
        }
        if (limits.maxDurationSeconds() <= 0 || limits.maxDurationSeconds() > policy.maxDurationSeconds()) {
            throw new ManifestVerificationException(
                    "Duration limit exceeds local policy maximum (" + policy.maxDurationSeconds() + "s)");
        }

        if (!policy.allowedNetworkPolicyProfiles().contains(payload.networkPolicyProfile())) {
            throw new ManifestVerificationException(
                    "Unapproved networkPolicyProfile: " + payload.networkPolicyProfile());
        }

        if (!policy.approvedRunnerImageDigests().isEmpty()
                && !policy.approvedRunnerImageDigests().contains(payload.runnerImageDigest())) {
            throw new ManifestVerificationException(
                    "Unapproved runnerImageDigest: " + payload.runnerImageDigest());
        }
    }
}
