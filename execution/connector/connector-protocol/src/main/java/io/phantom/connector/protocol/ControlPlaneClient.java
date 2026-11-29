package io.phantom.connector.protocol;

/**
 * Outbound client abstraction for PHANTOM Connector Protocol (PCP) v1 control-plane calls.
 */
public interface ControlPlaneClient {

    EnrollContracts.EnrollResponse enroll(EnrollContracts.EnrollRequest request);

    HeartbeatContracts.HeartbeatResponse sendHeartbeat(HeartbeatContracts.HeartbeatRequest request);

    JobContracts.PollJobsResponse pollJobs(JobContracts.PollJobsRequest request);

    JobContracts.AckJobResponse acknowledgeJob(JobContracts.AckJobRequest request);

    ObservationIngestionContracts.IngestObservationsBatchResponse ingestObservations(
            ObservationIngestionContracts.IngestObservationsBatchRequest request
    );

    default ExperimentExecutionContracts.ReportExperimentLifecycleResponse reportExperimentLifecycle(
            ExperimentExecutionContracts.ReportExperimentLifecycleRequest request
    ) {
        throw new UnsupportedOperationException("Experiment lifecycle reporting is not configured");
    }

    default ExperimentExecutionContracts.ReportExperimentResultResponse reportExperimentResult(
            ExperimentExecutionContracts.ReportExperimentResultRequest request
    ) {
        throw new UnsupportedOperationException("Experiment result reporting is not configured");
    }
}
