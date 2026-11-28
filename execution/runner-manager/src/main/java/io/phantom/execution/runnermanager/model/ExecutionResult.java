package io.phantom.execution.runnermanager.model;

import io.phantom.execution.runnermanager.lifecycle.RunnerState;

import java.time.Instant;
import java.util.UUID;

/**
 * Controlled execution result boundary.
 * Contains only status, timestamps, exit code, resource usage, and structured failure metadata—never
 * source code, environment secrets, or unrestricted logs.
 */
public record ExecutionResult(
        UUID jobId,
        RunnerState status,
        Instant startedAt,
        Instant completedAt,
        Integer exitCode,
        Integer cpuUsageMillicores,
        Integer memoryUsageMb,
        String failureCode,
        String failureSummary
) {
}
