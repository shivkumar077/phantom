package io.phantom.controlplane.integrations.github.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.phantom.controlplane.integrations.github.auth.GitHubInstallationToken;
import io.phantom.controlplane.integrations.github.config.GitHubAppProperties;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * java.net.http.HttpClient implementation of {@link GitHubApiClient}.
 * Never logs tokens or JWTs.
 */
@Service
public class HttpGitHubApiClient implements GitHubApiClient {

    private final GitHubAppProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public HttpGitHubApiClient(GitHubAppProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    @Override
    public GitHubInstallationToken createInstallationToken(String appJwt, long githubInstallationId) {
        URI uri = properties.apiBaseUrl().resolve(
                "/app/installations/" + githubInstallationId + "/access_tokens");
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer " + appJwt)
                .header("X-GitHub-Api-Version", "2022-11-28")
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();

        JsonNode json = send(request, "createInstallationToken");
        return new GitHubInstallationToken(
                json.path("token").asText(),
                Instant.parse(json.path("expires_at").asText())
        );
    }

    @Override
    public GitHubCheckRunContracts.CheckRunResponse createCheckRun(
            GitHubInstallationToken token,
            String owner,
            String repository,
            GitHubCheckRunContracts.CreateCheckRunRequest body
    ) {
        URI uri = properties.apiBaseUrl().resolve(
                "/repos/" + owner + "/" + repository + "/check-runs");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", body.name());
        payload.put("head_sha", body.headSha());
        if (body.status() != null) {
            payload.put("status", body.status());
        }
        if (body.externalId() != null) {
            payload.put("external_id", body.externalId());
        }
        if (body.startedAt() != null) {
            payload.put("started_at", body.startedAt().toString());
        }
        if (body.output() != null) {
            payload.put("output", body.output());
        }
        return sendCheckRunRequest("POST", uri, token, payload, "createCheckRun");
    }

    @Override
    public GitHubCheckRunContracts.CheckRunResponse updateCheckRun(
            GitHubInstallationToken token,
            String owner,
            String repository,
            long checkRunId,
            GitHubCheckRunContracts.UpdateCheckRunRequest body
    ) {
        URI uri = properties.apiBaseUrl().resolve(
                "/repos/" + owner + "/" + repository + "/check-runs/" + checkRunId);
        Map<String, Object> payload = new LinkedHashMap<>();
        if (body.status() != null) {
            payload.put("status", body.status());
        }
        if (body.conclusion() != null) {
            payload.put("conclusion", body.conclusion());
        }
        if (body.completedAt() != null) {
            payload.put("completed_at", body.completedAt().toString());
        }
        if (body.output() != null) {
            payload.put("output", body.output());
        }
        return sendCheckRunRequest("PATCH", uri, token, payload, "updateCheckRun");
    }

    private GitHubCheckRunContracts.CheckRunResponse sendCheckRunRequest(
            String method,
            URI uri,
            GitHubInstallationToken token,
            Map<String, Object> payload,
            String operation
    ) {
        try {
            String jsonBody = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(10))
                    .header("Accept", "application/vnd.github+json")
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + token.token())
                    .header("X-GitHub-Api-Version", "2022-11-28")
                    .method(method, HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();
            JsonNode json = send(request, operation);
            return new GitHubCheckRunContracts.CheckRunResponse(
                    json.path("id").asLong(),
                    json.path("name").asText(),
                    json.path("head_sha").asText(),
                    json.path("status").asText(),
                    json.path("conclusion").isNull() ? null : json.path("conclusion").asText(),
                    json.path("html_url").asText(null)
            );
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to serialize GitHub Check Run request", ex);
        }
    }

    private JsonNode send(HttpRequest request, String operation) {
        try {
            HttpResponse<String> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException(
                        "GitHub API " + operation + " failed with HTTP " + response.statusCode());
            }
            return objectMapper.readTree(response.body());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("GitHub API " + operation + " interrupted", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("GitHub API " + operation + " transport error", ex);
        }
    }
}
