package io.phantom.execution.runnermanager.lifecycle;

import io.phantom.execution.runnermanager.model.ExecutionResult;

import java.time.Instant;
import java.util.UUID;

/**
 * Tracks the single execution attempt associated with a jobId.
 */
public record ExecutionRecord(
        UUID jobId,
        String kubernetesJobName,
        RunnerState state,
        Instant createdAt,
        Instant updatedAt,
        ExecutionResult result
) {
    public ExecutionRecord withState(RunnerState nextState, Instant now) {
        return new ExecutionRecord(jobId, kubernetesJobName, nextState, createdAt, now, result);
    }

    public ExecutionRecord withJobNameAndState(String jobName, RunnerState nextState, Instant now) {
        return new ExecutionRecord(jobId, jobName, nextState, createdAt, now, result);
    }

    public ExecutionRecord withResult(ExecutionResult newResult, RunnerState nextState, Instant now) {
        return new ExecutionRecord(jobId, kubernetesJobName, nextState, createdAt, now, newResult);
    }
}
