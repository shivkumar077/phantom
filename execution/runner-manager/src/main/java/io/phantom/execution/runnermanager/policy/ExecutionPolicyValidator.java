package io.phantom.execution.runnermanager.policy;

import io.phantom.execution.runnermanager.model.ExecutionRequest;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Validates internal execution requests against strict local allowlists and digest-pinned image rules.
 */
public final class ExecutionPolicyValidator {

    private static final Pattern DIGEST_IMAGE_PATTERN = Pattern.compile(
            "^[a-z0-9]+(?:[._-][a-z0-9]+)*(?:/[a-z0-9._-]+)+@sha256:[0-9a-f]{64}$"
    );

    private final RunnerManagerProperties properties;

    public ExecutionPolicyValidator(RunnerManagerProperties properties) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    public void validate(ExecutionRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("ExecutionRequest must not be null");
        }
        if (request.jobId() == null || request.tenantId() == null || request.environmentId() == null) {
            throw new IllegalArgumentException("jobId, tenantId, and environmentId are required");
        }
        if (request.attemptNumber() < 1) {
            throw new IllegalArgumentException("attemptNumber must be >= 1");
        }
        if (request.commitSha() == null || !request.commitSha().matches("^[0-9a-f]{40}([0-9a-f]{24})?$")) {
            throw new IllegalArgumentException("commitSha must be a full 40 or 64 char hex SHA");
        }
        if (request.correlationId() == null || request.correlationId().isBlank()) {
            throw new IllegalArgumentException("correlationId is required");
        }
        if (request.executionProfile() == null
                || !properties.allowedProfiles().contains(request.executionProfile())) {
            throw new IllegalArgumentException(
                    "Unsupported execution profile: " + request.executionProfile());
        }

        validateImageReference(request.runnerImageDigest());

        if (request.cpuLimitMillicores() <= 0 || request.cpuLimitMillicores() > properties.maxCpuMillicores()) {
            throw new IllegalArgumentException(
                    "cpuLimitMillicores must be between 1 and " + properties.maxCpuMillicores());
        }
        if (request.memoryLimitMb() < 128 || request.memoryLimitMb() > properties.maxMemoryMb()) {
            throw new IllegalArgumentException(
                    "memoryLimitMb must be between 128 and " + properties.maxMemoryMb());
        }
        if (request.executionTimeout() == null
                || request.executionTimeout().isZero()
                || request.executionTimeout().isNegative()
                || request.executionTimeout().compareTo(properties.maxExecutionTimeout()) > 0) {
            throw new IllegalArgumentException(
                    "executionTimeout must be positive and at most " + properties.maxExecutionTimeout());
        }
        if (request.networkPolicyProfile() == null
                || !properties.allowedNetworkPolicyProfiles().contains(request.networkPolicyProfile())) {
            throw new IllegalArgumentException(
                    "Unapproved networkPolicyProfile: " + request.networkPolicyProfile());
        }
    }

    private void validateImageReference(String imageRef) {
        if (imageRef == null || imageRef.isBlank()) {
            throw new IllegalArgumentException("runnerImageDigest is required");
        }
        if (imageRef.contains(":latest") || !DIGEST_IMAGE_PATTERN.matcher(imageRef).matches()) {
            throw new IllegalArgumentException(
                    "Runner image must be an immutable digest-pinned reference (<registry>/<repo>@sha256:...): "
                            + imageRef);
        }
        if (!properties.trustedRunnerImages().isEmpty()
                && !properties.trustedRunnerImages().contains(imageRef)) {
            throw new IllegalArgumentException(
                    "Runner image is not in trustedRunnerImages allowlist: " + imageRef);
        }
    }
}
