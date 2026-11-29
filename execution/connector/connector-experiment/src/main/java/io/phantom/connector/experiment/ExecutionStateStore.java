package io.phantom.connector.experiment;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Durable persistence abstraction for experiment execution records and fencing tokens.
 */
public interface ExecutionStateStore {

    void save(ExperimentExecutionRecord record);

    Optional<ExperimentExecutionRecord> findByExecutionId(UUID executionId);

    Optional<ExperimentExecutionRecord> findByContractId(UUID contractId);

    List<ExperimentExecutionRecord> findAll();

    long nextFencingToken();
}
