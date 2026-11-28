package io.phantom.connector.runner;

import io.phantom.connector.manifest.ExecutionManifestPayload;

import java.util.UUID;

/**
 * Trust-boundary interface between the trusted connector and isolated local execution runners.
 * Actual runner provisioning is deferred to a later milestone.
 */
public interface RunnerClient {

    RunnerProvisioningResult submitVerifiedJob(RunnerJobRequest request);

    record RunnerJobRequest(ExecutionManifestPayload verifiedManifest) {
    }

    record RunnerProvisioningResult(UUID jobId, boolean accepted, String message) {
    }
}
