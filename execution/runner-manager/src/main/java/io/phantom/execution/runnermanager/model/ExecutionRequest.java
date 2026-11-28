package io.phantom.execution.runnermanager.model;

import java.time.Duration;
import java.util.UUID;

/**
 * Validated internal execution request passed across the trusted connector boundary.
 * Intentionally excludes arbitrary commands, arguments, environment variables, or volume mounts.
 */
public record ExecutionRequest(
        UUID jobId,
        UUID tenantId,
        UUID environmentId,
        int attemptNumber,
        String commitSha,
        RunnerExecutionProfile executionProfile,
        String runnerImageDigest,
        int cpuLimitMillicores,
        int memoryLimitMb,
        Duration executionTimeout,
        String networkPolicyProfile,
        String correlationId
) {
}
