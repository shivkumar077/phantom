package io.phantom.connector.experiment;

import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentContractPayload;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentExecutionProfile;

import java.util.List;
import java.util.UUID;

/**
 * Controlled experiment adapter interface. Future fault-injection adapters must implement
 * this boundary without bypassing policy, contract verification, or cleanup guarantees.
 */
public interface ExperimentAdapter {

    record AdapterExecutionOutput(
            boolean succeeded,
            boolean timedOut,
            boolean cancelled,
            long cpuUsedMillicores,
            long memoryUsedMb,
            long durationMillis,
            List<String> rawValidationChecks,
            List<String> errorCodes
    ) {
    }

    ExperimentExecutionProfile profile();

    String provision(UUID executionId, long fencingToken, ExperimentContractPayload contract);

    AdapterExecutionOutput execute(String workloadHandle, ExperimentContractPayload contract);

    boolean cancel(String workloadHandle);

    boolean cleanup(String workloadHandle);
}
