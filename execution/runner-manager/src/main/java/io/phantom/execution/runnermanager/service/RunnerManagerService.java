package io.phantom.execution.runnermanager.service;

import io.fabric8.kubernetes.api.model.batch.v1.Job;
import io.phantom.execution.runnermanager.k8s.KubernetesJobProvisioner;
import io.phantom.execution.runnermanager.k8s.KubernetesJobSpecBuilder;
import io.phantom.execution.runnermanager.lifecycle.ExecutionRecord;
import io.phantom.execution.runnermanager.lifecycle.RunnerLifecycleManager;
import io.phantom.execution.runnermanager.lifecycle.RunnerState;
import io.phantom.execution.runnermanager.model.ExecutionRequest;
import io.phantom.execution.runnermanager.model.ExecutionResult;
import io.phantom.execution.runnermanager.policy.ExecutionPolicyValidator;

import java.util.Objects;
import java.util.UUID;

/**
 * Trusted internal service coordinating policy validation, idempotent lifecycle tracking,
 * hardened Kubernetes Job provisioning, result collection, and cleanup.
 */
public final class RunnerManagerService {

    private final ExecutionPolicyValidator policyValidator;
    private final RunnerLifecycleManager lifecycleManager;
    private final KubernetesJobSpecBuilder jobSpecBuilder;
    private final KubernetesJobProvisioner jobProvisioner;

    public RunnerManagerService(
            ExecutionPolicyValidator policyValidator,
            RunnerLifecycleManager lifecycleManager,
            KubernetesJobSpecBuilder jobSpecBuilder,
            KubernetesJobProvisioner jobProvisioner
    ) {
        this.policyValidator = Objects.requireNonNull(policyValidator);
        this.lifecycleManager = Objects.requireNonNull(lifecycleManager);
        this.jobSpecBuilder = Objects.requireNonNull(jobSpecBuilder);
        this.jobProvisioner = Objects.requireNonNull(jobProvisioner);
    }

    /**
     * Provisions an isolated Kubernetes Job idempotently for the given request.
     * Duplicate requests with the same jobId return the existing record without creating a second Job.
     */
    public ExecutionRecord provision(ExecutionRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        String jobName = KubernetesJobSpecBuilder.jobNameFor(request.jobId(), request.attemptNumber());

        if (!lifecycleManager.registerIfNew(request.jobId(), jobName)) {
            return lifecycleManager.findRecord(request.jobId()).orElseThrow();
        }

        lifecycleManager.transition(request.jobId(), RunnerState.VALIDATING);
        try {
            policyValidator.validate(request);
        } catch (RuntimeException ex) {
            lifecycleManager.transition(request.jobId(), RunnerState.REJECTED);
            throw ex;
        }

        lifecycleManager.transition(request.jobId(), RunnerState.PROVISIONING);
        try {
            Job job = jobSpecBuilder.build(request);
            jobProvisioner.submit(job);
            return lifecycleManager.transition(request.jobId(), RunnerState.PROVISIONED);
        } catch (RuntimeException ex) {
            lifecycleManager.transition(request.jobId(), RunnerState.FAILED);
            throw ex;
        }
    }

    public ExecutionResult collectStatus(UUID jobId) {
        ExecutionRecord record = lifecycleManager.findRecord(jobId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown jobId: " + jobId));
        ExecutionResult observed = jobProvisioner.observeStatus(jobId, record.kubernetesJobName());
        if (observed.status() == RunnerState.COMPLETED
                || observed.status() == RunnerState.FAILED
                || observed.status() == RunnerState.TIMED_OUT) {
            if (record.state() == RunnerState.PROVISIONED) {
                lifecycleManager.transition(jobId, RunnerState.RUNNING);
            }
            if (lifecycleManager.findRecord(jobId).orElseThrow().state() == RunnerState.RUNNING) {
                lifecycleManager.transition(jobId, RunnerState.COLLECTING_RESULTS);
            }
            lifecycleManager.recordResult(jobId, observed, observed.status());
        }
        return observed;
    }

    public ExecutionRecord cleanup(UUID jobId) {
        ExecutionRecord record = lifecycleManager.findRecord(jobId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown jobId: " + jobId));
        if (record.state() == RunnerState.CLEANED_UP || record.state() == RunnerState.REJECTED) {
            return record;
        }
        if (record.state() != RunnerState.CLEANUP_PENDING) {
            lifecycleManager.transition(jobId, RunnerState.CLEANUP_PENDING);
        }
        jobProvisioner.cleanup(record.kubernetesJobName());
        return lifecycleManager.transition(jobId, RunnerState.CLEANED_UP);
    }
}
