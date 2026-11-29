package io.phantom.connector.experiment;

import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentContractPayload;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentExecutionProfile;

import java.util.Objects;
import java.util.UUID;

/**
 * SANDBOX_VALIDATION adapter: provisions an isolated, non-destructive validation workload
 * only inside an explicitly configured non-production sandbox via {@link WorkloadProvisioner}.
 */
public final class SandboxValidationExperimentAdapter implements ExperimentAdapter {

    private final boolean sandboxEnabled;
    private final WorkloadProvisioner provisioner;

    public SandboxValidationExperimentAdapter(boolean sandboxEnabled, WorkloadProvisioner provisioner) {
        this.sandboxEnabled = sandboxEnabled;
        this.provisioner = Objects.requireNonNull(provisioner, "provisioner must not be null");
    }

    @Override
    public ExperimentExecutionProfile profile() {
        return ExperimentExecutionProfile.SANDBOX_VALIDATION;
    }

    @Override
    public String provision(UUID executionId, long fencingToken, ExperimentContractPayload contract) {
        if (!sandboxEnabled) {
            throw new IllegalStateException("SANDBOX_VALIDATION adapter is disabled in this environment");
        }
        if ("PRODUCTION".equalsIgnoreCase(contract.environmentType())) {
            throw new IllegalStateException("SANDBOX_VALIDATION cannot run in PRODUCTION");
        }
        return provisioner.provision(executionId, fencingToken, contract);
    }

    @Override
    public AdapterExecutionOutput execute(String workloadHandle, ExperimentContractPayload contract) {
        WorkloadProvisioner.WorkloadOutcome outcome = provisioner.executeAndWait(workloadHandle, contract);
        return new AdapterExecutionOutput(
                outcome.succeeded(),
                outcome.timedOut(),
                false,
                outcome.cpuUsedMillicores(),
                outcome.memoryUsedMb(),
                outcome.durationMillis(),
                outcome.rawChecks(),
                outcome.errorCodes()
        );
    }

    @Override
    public boolean cancel(String workloadHandle) {
        return provisioner.cancel(workloadHandle);
    }

    @Override
    public boolean cleanup(String workloadHandle) {
        return provisioner.cleanup(workloadHandle);
    }
}
