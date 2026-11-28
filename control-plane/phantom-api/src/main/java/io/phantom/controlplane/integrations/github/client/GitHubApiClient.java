package io.phantom.controlplane.integrations.github.client;

import io.phantom.controlplane.integrations.github.auth.GitHubInstallationToken;

/**
 * Abstraction for outbound GitHub App REST API calls (installation tokens and Check Runs).
 */
public interface GitHubApiClient {

    GitHubInstallationToken createInstallationToken(String appJwt, long githubInstallationId);

    GitHubCheckRunContracts.CheckRunResponse createCheckRun(
            GitHubInstallationToken token,
            String owner,
            String repository,
            GitHubCheckRunContracts.CreateCheckRunRequest request
    );

    GitHubCheckRunContracts.CheckRunResponse updateCheckRun(
            GitHubInstallationToken token,
            String owner,
            String repository,
            long checkRunId,
            GitHubCheckRunContracts.UpdateCheckRunRequest request
    );
}
