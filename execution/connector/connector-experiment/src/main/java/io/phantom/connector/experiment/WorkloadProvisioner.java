package io.phantom.connector.experiment;

import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentContractPayload;

import java.util.List;
import java.util.UUID;

/**
 * Trusted local execution manager boundary for provisioning and cleaning up disposable
 * isolated experiment validation workloads.
 */
public interface WorkloadProvisioner {

    record WorkloadOutcome(
            boolean succeeded,
            boolean timedOut,
            long cpuUsedMillicores,
            long memoryUsedMb,
            long durationMillis,
            List<String> rawChecks,
            List<String> errorCodes
    ) {
    }

    /**
     * Provisions a disposable, isolated workload for the verified contract and fencing token.
     * Returns an opaque workload handle (e.g. Kubernetes Job name).
     */
    String provision(UUID executionId, long fencingToken, ExperimentContractPayload contract);

    /**
     * Runs the allowlisted validation workload and awaits completion up to the contract deadline.
     */
    WorkloadOutcome executeAndWait(String workloadHandle, ExperimentContractPayload contract);

    /**
     * Requests cancellation of an active workload and returns whether cancellation was observed.
     */
    boolean cancel(String workloadHandle);

    /**
     * Deletes disposable workload resources. Must return true only when cleanup is confirmed.
     */
    boolean cleanup(String workloadHandle);
}
