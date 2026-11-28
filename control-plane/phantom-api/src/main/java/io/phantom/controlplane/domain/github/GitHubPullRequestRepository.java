package io.phantom.controlplane.domain.github;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface GitHubPullRequestRepository extends JpaRepository<GitHubPullRequest, UUID> {

    Optional<GitHubPullRequest> findByRepositoryIdAndGithubPrNumber(UUID repositoryId, int githubPrNumber);
}
