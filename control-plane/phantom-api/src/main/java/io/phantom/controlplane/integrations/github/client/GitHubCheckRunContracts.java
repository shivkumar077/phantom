package io.phantom.controlplane.integrations.github.client;

import java.time.Instant;
import java.util.regex.Pattern;

/**
 * Request and response DTOs for GitHub Check Runs bound to an exact commit SHA.
 */
public final class GitHubCheckRunContracts {

    private static final Pattern COMMIT_SHA_PATTERN = Pattern.compile("^[0-9a-f]{40}([0-9a-f]{24})?$");

    private GitHubCheckRunContracts() {
    }

    public record CheckRunOutput(
            String title,
            String summary,
            String text
    ) {
    }

    public record CreateCheckRunRequest(
            String name,
            String headSha,
            String status,
            String externalId,
            Instant startedAt,
            CheckRunOutput output
    ) {
        public CreateCheckRunRequest {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("name is required");
            }
            if (headSha == null || !COMMIT_SHA_PATTERN.matcher(headSha).matches()) {
                throw new IllegalArgumentException("headSha must be a valid commit SHA");
            }
        }
    }

    public record UpdateCheckRunRequest(
            String status,
            String conclusion,
            Instant completedAt,
            CheckRunOutput output
    ) {
    }

    public record CheckRunResponse(
            long id,
            String name,
            String headSha,
            String status,
            String conclusion,
            String htmlUrl
    ) {
    }
}
