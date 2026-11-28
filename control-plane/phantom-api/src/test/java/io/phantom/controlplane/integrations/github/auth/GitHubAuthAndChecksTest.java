package io.phantom.controlplane.integrations.github.auth;

import io.phantom.controlplane.integrations.github.client.GitHubApiClient;
import io.phantom.controlplane.integrations.github.client.GitHubCheckRunContracts;
import io.phantom.controlplane.integrations.github.config.GitHubAppProperties;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GitHubAuthAndChecksTest {

    @Test
    void generatesAppJwtAndRefreshesExpiredInstallationToken() throws Exception {
        KeyPair rsa = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        String pem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getEncoder().encodeToString(rsa.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----";

        GitHubAppProperties props = new GitHubAppProperties(
                "98765", pem, "sec", URI.create("https://api.github.com"), 1_048_576, 60);

        Instant t0 = Instant.parse("2026-11-29T00:00:00Z");
        Clock mutableClock = new Clock() {
            private Instant current = t0;

            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return current;
            }
        };

        GitHubAppJwtGenerator jwtGenerator = new GitHubAppJwtGenerator(props, mutableClock);
        String jwt = jwtGenerator.generateAppJwt();
        assertThat(jwt.split("\\.")).hasSize(3);

        GitHubApiClient apiClient = mock(GitHubApiClient.class);
        AtomicInteger calls = new AtomicInteger(0);
        when(apiClient.createInstallationToken(anyString(), eq(1001L)))
                .thenAnswer(inv -> {
                    int n = calls.incrementAndGet();
                    return new GitHubInstallationToken(
                            "ghs_test_token_" + n,
                            n == 1 ? t0.plusSeconds(30) : t0.plusSeconds(3600)
                    );
                });

        GitHubAppAuthService authService = new GitHubAppAuthService(jwtGenerator, apiClient, props, mutableClock);

        // First call fetches token expiring in 30s (within 60s skew -> immediately expiring)
        GitHubInstallationToken first = authService.getInstallationToken(1001L);
        assertThat(first.toString()).doesNotContain("ghs_test_token_1");

        // Second call sees 30s <= 60s skew and refreshes
        GitHubInstallationToken refreshed = authService.getInstallationToken(1001L);
        assertThat(refreshed.token()).isEqualTo("ghs_test_token_2");

        // Third call uses cached fresh token (expires in 3600s > 60s skew)
        GitHubInstallationToken cached = authService.getInstallationToken(1001L);
        assertThat(cached.token()).isEqualTo("ghs_test_token_2");
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void checkRunRequestRequiresExactCommitSha() {
        String sha = "a".repeat(40);
        GitHubCheckRunContracts.CreateCheckRunRequest valid = new GitHubCheckRunContracts.CreateCheckRunRequest(
                "PHANTOM Reliability", sha, "queued", "job-1", Instant.now(), null);
        assertThat(valid.headSha()).isEqualTo(sha);

        assertThatThrownBy(() -> new GitHubCheckRunContracts.CreateCheckRunRequest(
                "PHANTOM Reliability", "main", "queued", "job-1", Instant.now(), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("commit SHA");
    }
}
