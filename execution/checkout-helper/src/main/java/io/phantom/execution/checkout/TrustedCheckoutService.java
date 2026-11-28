package io.phantom.execution.checkout;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Trusted source checkout orchestrator. Clones, checks out exact commit SHA,
 * verifies HEAD SHA, strips .git metadata before runner handoff, and immediately discards credentials.
 */
public final class TrustedCheckoutService {

    private final ScopedCheckoutCredential.Provider credentialProvider;
    private final GitCommandExecutor gitExecutor;
    private final WorkspaceStager workspaceStager;

    public TrustedCheckoutService(
            ScopedCheckoutCredential.Provider credentialProvider,
            GitCommandExecutor gitExecutor,
            WorkspaceStager workspaceStager
    ) {
        this.credentialProvider = Objects.requireNonNull(credentialProvider);
        this.gitExecutor = Objects.requireNonNull(gitExecutor);
        this.workspaceStager = Objects.requireNonNull(workspaceStager);
    }

    public Path checkout(CheckoutRequest request) throws IOException {
        validateRepositoryUrl(request.repositoryHttpsUrl());
        Path jobWorkspace = workspaceStager.createAttemptWorkspace(
                request.workspaceRoot(),
                request.tenantId(),
                request.jobId(),
                request.attemptNumber()
        );

        try (ScopedCheckoutCredential credential = credentialProvider.obtainForJob(
                request.jobId(), request.repositoryHttpsUrl())) {
            if (credential.isExpired(Instant.now())) {
                throw new SecurityException("Checkout credential is expired");
            }

            GitCommandExecutor.GitResult cloneResult = gitExecutor.execute(
                    jobWorkspace.getParent(),
                    List.of("clone", "--no-checkout", "--depth", "1",
                            request.repositoryHttpsUrl(), jobWorkspace.toString()),
                    credential
            );
            if (cloneResult.exitCode() != 0) {
                throw new IllegalStateException("Git clone failed: " + cloneResult.stderr());
            }

            GitCommandExecutor.GitResult fetchResult = gitExecutor.execute(
                    jobWorkspace,
                    List.of("fetch", "--depth", "1", "origin", request.commitSha()),
                    credential
            );
            if (fetchResult.exitCode() != 0) {
                throw new IllegalStateException("Git fetch failed: " + fetchResult.stderr());
            }

            GitCommandExecutor.GitResult checkoutResult = gitExecutor.execute(
                    jobWorkspace,
                    List.of("checkout", "--detach", request.commitSha()),
                    credential
            );
            if (checkoutResult.exitCode() != 0) {
                throw new IllegalStateException("Git checkout failed: " + checkoutResult.stderr());
            }

            GitCommandExecutor.GitResult headResult = gitExecutor.execute(
                    jobWorkspace,
                    List.of("rev-parse", "HEAD"),
                    credential
            );
            String actualHead = headResult.stdout() == null ? "" : headResult.stdout().trim();
            if (headResult.exitCode() != 0 || !request.commitSha().equalsIgnoreCase(actualHead)) {
                throw new SecurityException(
                        "HEAD SHA verification failed: expected " + request.commitSha() + ", got " + actualHead);
            }

            // Remove .git metadata so remote URLs/git config never enter the untrusted runner
            workspaceStager.cleanup(jobWorkspace.resolve(".git"));
            workspaceStager.verifySizeAndNoSymlinks(jobWorkspace, request.maxWorkspaceBytes());
            return jobWorkspace;
        } catch (RuntimeException | IOException ex) {
            workspaceStager.cleanup(jobWorkspace);
            throw ex;
        }
    }

    private void validateRepositoryUrl(String url) {
        URI uri = URI.create(url);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
            throw new IllegalArgumentException("Repository URL must be HTTPS without embedded credentials");
        }
    }
}
