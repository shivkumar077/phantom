package io.phantom.connector.orchestration;

import io.phantom.connector.manifest.ExecutionManifestPayload;
import io.phantom.connector.manifest.ManifestVerifier;
import io.phantom.connector.manifest.SignedExecutionManifest;
import io.phantom.connector.runner.RunnerClient;

import java.util.Objects;

/**
 * Coordinates job acceptance by verifying signed manifests before any runner boundary call.
 */
public final class JobCoordinator {

    private final ManifestVerifier manifestVerifier;
    private final RunnerClient runnerClient;

    public JobCoordinator(ManifestVerifier manifestVerifier, RunnerClient runnerClient) {
        this.manifestVerifier = Objects.requireNonNull(manifestVerifier);
        this.runnerClient = Objects.requireNonNull(runnerClient);
    }

    public RunnerClient.RunnerProvisioningResult acceptAndDispatch(SignedExecutionManifest manifest) {
        ExecutionManifestPayload verified = manifestVerifier.verify(manifest);
        return runnerClient.submitVerifiedJob(new RunnerClient.RunnerJobRequest(verified));
    }
}
