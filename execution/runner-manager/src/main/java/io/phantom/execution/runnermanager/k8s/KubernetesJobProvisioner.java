package io.phantom.execution.runnermanager.k8s;

import io.fabric8.kubernetes.api.model.batch.v1.Job;
import io.fabric8.kubernetes.api.model.batch.v1.JobCondition;
import io.fabric8.kubernetes.api.model.batch.v1.JobStatus;
import io.fabric8.kubernetes.client.KubernetesClient;
import io.phantom.execution.runnermanager.lifecycle.RunnerState;
import io.phantom.execution.runnermanager.model.ExecutionResult;
import io.phantom.execution.runnermanager.policy.RunnerManagerProperties;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Submits, observes, and safely cleans up disposable Kubernetes Jobs.
 */
public final class KubernetesJobProvisioner {

    private final KubernetesClient client;
    private final RunnerManagerProperties properties;
    private final Clock clock;

    public KubernetesJobProvisioner(
            KubernetesClient client,
            RunnerManagerProperties properties,
            Clock clock
    ) {
        this.client = Objects.requireNonNull(client, "client must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    public Job submit(Job job) {
        return client.batch().v1().jobs()
                .inNamespace(properties.executionNamespace())
                .resource(job)
                .create();
    }

    public ExecutionResult observeStatus(UUID jobId, String k8sJobName) {
        Job job = client.batch().v1().jobs()
                .inNamespace(properties.executionNamespace())
                .withName(k8sJobName)
                .get();

        if (job == null || job.getStatus() == null) {
            return new ExecutionResult(
                    jobId, RunnerState.PROVISIONED, null, null, null, null, null, null, null);
        }

        JobStatus status = job.getStatus();
        Instant startedAt = status.getStartTime() != null ? Instant.parse(status.getStartTime()) : null;
        Instant completedAt = status.getCompletionTime() != null
                ? Instant.parse(status.getCompletionTime()) : null;

        if (isTimedOut(status)) {
            return new ExecutionResult(
                    jobId,
                    RunnerState.TIMED_OUT,
                    startedAt,
                    completedAt != null ? completedAt : Instant.now(clock),
                    null,
                    null,
                    null,
                    "DEADLINE_EXCEEDED",
                    "Execution exceeded activeDeadlineSeconds"
            );
        }
        if (status.getSucceeded() != null && status.getSucceeded() > 0) {
            return new ExecutionResult(
                    jobId, RunnerState.COMPLETED, startedAt, completedAt, 0, null, null, null, null);
        }
        if (status.getFailed() != null && status.getFailed() > 0) {
            return new ExecutionResult(
                    jobId,
                    RunnerState.FAILED,
                    startedAt,
                    completedAt != null ? completedAt : Instant.now(clock),
                    1,
                    null,
                    null,
                    "EXECUTION_FAILED",
                    "Isolated execution job terminated with failure"
            );
        }
        RunnerState current = (status.getActive() != null && status.getActive() > 0)
                ? RunnerState.RUNNING
                : RunnerState.PROVISIONED;
        return new ExecutionResult(jobId, current, startedAt, null, null, null, null, null, null);
    }

    /**
     * Safely deletes the Kubernetes Job and its Pods. Idempotent if already absent.
     */
    public boolean cleanup(String k8sJobName) {
        var resource = client.batch().v1().jobs()
                .inNamespace(properties.executionNamespace())
                .withName(k8sJobName);
        if (resource.get() == null) {
            return true;
        }
        return !resource.delete().isEmpty();
    }

    private boolean isTimedOut(JobStatus status) {
        if (status.getConditions() == null) {
            return false;
        }
        for (JobCondition condition : status.getConditions()) {
            if ("Failed".equals(condition.getType())
                    && "DeadlineExceeded".equals(condition.getReason())) {
                return true;
            }
        }
        return false;
    }
}
