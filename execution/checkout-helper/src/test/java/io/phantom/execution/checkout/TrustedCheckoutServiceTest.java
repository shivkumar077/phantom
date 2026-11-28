package io.phantom.execution.checkout;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TrustedCheckoutServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void checksOutAuthorizedRepoVerifiesHeadShaStripsGitAndClearsCredential() throws Exception {
        String expectedSha = "a".repeat(40);
        ScopedCheckoutCredential cred = new ScopedCheckoutCredential(
                "ghs_secret_checkout_token_12345", Instant.now().plusSeconds(120));

        GitCommandExecutor mockGit = (workingDir, args, c) -> {
            if (args.contains("rev-parse")) {
                return new GitCommandExecutor.GitResult(0, expectedSha + "\n", "");
            }
            return new GitCommandExecutor.GitResult(0, "", "");
        };

        TrustedCheckoutService service = new TrustedCheckoutService(
                (jobId, url) -> cred, mockGit, new WorkspaceStager());

        UUID tenantId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        Path workspace = service.checkout(new CheckoutRequest(
                tenantId, jobId, 1, "https://github.com/acme/payments.git", expectedSha, tempDir, 10_000_000L));

        assertThat(workspace).isEqualTo(
                tempDir.resolve(tenantId.toString()).resolve(jobId.toString()).resolve("attempt-1"));
        assertThat(Files.exists(workspace)).isTrue();
        assertThat(Files.exists(workspace.resolve(".git"))).isFalse();
        assertThat(cred.isCleared()).isTrue();
        assertThat(cred.toString()).doesNotContain("ghs_secret_checkout_token_12345");
    }

    @Test
    void rejectsHeadShaMismatchAndCleansUpWorkspaceAndCredential() {
        String expectedSha = "a".repeat(40);
        String wrongSha = "b".repeat(40);
        ScopedCheckoutCredential cred = new ScopedCheckoutCredential(
                "ghs_secret_token_999", Instant.now().plusSeconds(120));

        GitCommandExecutor mockGit = (workingDir, args, c) -> {
            if (args.contains("rev-parse")) {
                return new GitCommandExecutor.GitResult(0, wrongSha, "");
            }
            return new GitCommandExecutor.GitResult(0, "", "");
        };

        TrustedCheckoutService service = new TrustedCheckoutService(
                (jobId, url) -> cred, mockGit, new WorkspaceStager());

        UUID tenantId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        assertThatThrownBy(() -> service.checkout(new CheckoutRequest(
                tenantId, jobId, 1, "https://github.com/acme/payments.git", expectedSha, tempDir, 10_000_000L)))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("HEAD SHA verification failed");

        assertThat(cred.isCleared()).isTrue();
        assertThat(Files.exists(tempDir.resolve(tenantId.toString()).resolve(jobId.toString()).resolve("attempt-1"))).isFalse();
    }

    @Test
    void rejectsInvalidInputsAndExpiredCredentialsAndRedactsTokens() {
        ScopedCheckoutCredential cred = new ScopedCheckoutCredential(
                "ghs_top_secret_token", Instant.now().plusSeconds(60));
        String redacted = ProcessBuilderGitExecutor.redact(
                "fatal: https://x-access-token:ghs_top_secret_token@github.com/acme/repo.git failed", cred);
        assertThat(redacted).doesNotContain("ghs_top_secret_token");

        TrustedCheckoutService service = new TrustedCheckoutService(
                (jobId, url) -> cred,
                (dir, args, c) -> new GitCommandExecutor.GitResult(0, "", ""),
                new WorkspaceStager());

        UUID tenantId = UUID.randomUUID();
        assertThatThrownBy(() -> service.checkout(new CheckoutRequest(
                tenantId, UUID.randomUUID(), 1, "http://insecure.local/repo.git", "a".repeat(40), tempDir, 1024L)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("HTTPS");

        assertThatThrownBy(() -> new CheckoutRequest(
                tenantId, UUID.randomUUID(), 1, "https://github.com/acme/repo.git", "main", tempDir, 1024L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("hex SHA");

        ScopedCheckoutCredential expiredCred = new ScopedCheckoutCredential(
                "ghs_expired_token", Instant.now().minusSeconds(10));
        TrustedCheckoutService expiredService = new TrustedCheckoutService(
                (jobId, url) -> expiredCred,
                (dir, args, c) -> new GitCommandExecutor.GitResult(0, "", ""),
                new WorkspaceStager());
        UUID expiredJobId = UUID.randomUUID();
        assertThatThrownBy(() -> expiredService.checkout(new CheckoutRequest(
                tenantId, expiredJobId, 1, "https://github.com/acme/repo.git", "a".repeat(40), tempDir, 1024L)))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("expired");
        assertThat(expiredCred.isCleared()).isTrue();
    }
}
