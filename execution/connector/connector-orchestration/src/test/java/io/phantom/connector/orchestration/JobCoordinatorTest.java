package io.phantom.connector.orchestration;

import io.phantom.connector.manifest.ConservativeManifestPolicyValidator;
import io.phantom.connector.manifest.ExecutionManifestPayload;
import io.phantom.connector.manifest.ExecutionPolicy;
import io.phantom.connector.manifest.InMemoryReplayProtectionCache;
import io.phantom.connector.manifest.ManifestVerificationException;
import io.phantom.connector.manifest.ManifestVerifier;
import io.phantom.connector.manifest.ResourceLimits;
import io.phantom.connector.manifest.SignedExecutionManifest;
import io.phantom.connector.protocol.PcpProtocol;
import io.phantom.connector.runner.RunnerClient;
import io.phantom.connector.security.CanonicalJsonSerializer;
import io.phantom.connector.security.Ed25519SignatureVerifier;
import io.phantom.connector.security.InMemoryTrustedPublicKeyProvider;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class JobCoordinatorTest {

    @Test
    void invalidManifestNeverReachesRunnerClient() {
        ManifestVerifier verifier = new ManifestVerifier(
                new CanonicalJsonSerializer(),
                new Ed25519SignatureVerifier(),
                new InMemoryTrustedPublicKeyProvider(),
                new ConservativeManifestPolicyValidator(ExecutionPolicy.conservativeDefaults()),
                new InMemoryReplayProtectionCache(),
                Clock.systemUTC()
        );
        RunnerClient runnerClient = mock(RunnerClient.class);
        JobCoordinator coordinator = new JobCoordinator(verifier, runnerClient);

        ExecutionManifestPayload payload = new ExecutionManifestPayload(
                PcpProtocol.VERSION,
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                Instant.now(),
                Instant.now().plusSeconds(60),
                "nonce-1",
                "repo-1",
                "a".repeat(40),
                "JAVA_UNIT_TEST",
                "sha256:" + "b".repeat(64),
                new ResourceLimits(1000, 1024, 120),
                "ISOLATED",
                List.of()
        );
        SignedExecutionManifest untrusted = new SignedExecutionManifest(payload, "unknown-key", "invalid");

        assertThatThrownBy(() -> coordinator.acceptAndDispatch(untrusted))
                .isInstanceOf(ManifestVerificationException.class);

        verify(runnerClient, never()).submitVerifiedJob(any());
    }
}
