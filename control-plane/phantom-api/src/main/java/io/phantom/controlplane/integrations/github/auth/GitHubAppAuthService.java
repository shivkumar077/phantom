package io.phantom.controlplane.integrations.github.auth;

import io.phantom.controlplane.integrations.github.client.GitHubApiClient;
import io.phantom.controlplane.integrations.github.config.GitHubAppProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages short-lived GitHub App installation tokens with expiration awareness.
 */
@Service
public class GitHubAppAuthService {

    private final GitHubAppJwtGenerator jwtGenerator;
    private final GitHubApiClient gitHubApiClient;
    private final GitHubAppProperties properties;
    private final Clock clock;
    private final Map<Long, GitHubInstallationToken> tokenCache = new ConcurrentHashMap<>();

    @Autowired
    public GitHubAppAuthService(
            GitHubAppJwtGenerator jwtGenerator,
            GitHubApiClient gitHubApiClient,
            GitHubAppProperties properties
    ) {
        this(jwtGenerator, gitHubApiClient, properties, Clock.systemUTC());
    }

    GitHubAppAuthService(
            GitHubAppJwtGenerator jwtGenerator,
            GitHubApiClient gitHubApiClient,
            GitHubAppProperties properties,
            Clock clock
    ) {
        this.jwtGenerator = jwtGenerator;
        this.gitHubApiClient = gitHubApiClient;
        this.properties = properties;
        this.clock = clock;
    }

    public GitHubInstallationToken getInstallationToken(long githubInstallationId) {
        Instant now = Instant.now(clock);
        Duration skew = Duration.ofSeconds(properties.tokenSkewSeconds());
        GitHubInstallationToken cached = tokenCache.get(githubInstallationId);
        if (cached != null && !cached.isExpiredOrExpiring(now, skew)) {
            return cached;
        }
        String appJwt = jwtGenerator.generateAppJwt();
        GitHubInstallationToken fresh = gitHubApiClient.createInstallationToken(
                appJwt, githubInstallationId);
        tokenCache.put(githubInstallationId, fresh);
        return fresh;
    }
}
