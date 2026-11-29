package io.phantom.connector.experiment;

import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentContractPayload;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentExecutionProfile;

import java.util.List;
import java.util.UUID;

/**
 * DRY_RUN adapter: executes the full verified lifecycle without provisioning or mutating
 * any customer infrastructure.
 */
public final class DryRunExperimentAdapter implements ExperimentAdapter {

    @Override
    public ExperimentExecutionProfile profile() {
        return ExperimentExecutionProfile.DRY_RUN;
    }

    @Override
    public String provision(UUID executionId, long fencingToken, ExperimentContractPayload contract) {
        return "dry-run:" + executionId + ":" + fencingToken;
    }

    @Override
    public AdapterExecutionOutput execute(String workloadHandle, ExperimentContractPayload contract) {
        return new AdapterExecutionOutput(
                true,
                false,
                false,
                0L,
                0L,
                1L,
                List.of(
                        "DRY_RUN: Verified contract " + contract.contractId()
                                + " for scenario " + contract.scenarioType(),
                        "DRY_RUN: Target scope " + contract.targetScope()
                                + " validated without infrastructure mutation"
                ),
                List.of()
        );
    }

    @Override
    public boolean cancel(String workloadHandle) {
        return true;
    }

    @Override
    public boolean cleanup(String workloadHandle) {
        return true;
    }
}
