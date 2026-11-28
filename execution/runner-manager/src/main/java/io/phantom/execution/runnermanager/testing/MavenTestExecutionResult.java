package io.phantom.execution.runnermanager.testing;

import io.phantom.execution.runnermanager.lifecycle.RunnerState;
import io.phantom.execution.runnermanager.model.RunnerExecutionProfile;

import java.util.UUID;

/**
 * Bounded, sanitized structured result produced from Maven Surefire execution.
 */
public record MavenTestExecutionResult(
        UUID jobId,
        String commitSha,
        RunnerExecutionProfile executionProfile,
        RunnerState status,
        int totalTests,
        int passedTests,
        int failedTests,
        int skippedTests,
        long durationMs,
        int exitCode,
        String failureCategory,
        String summary
) {
}
