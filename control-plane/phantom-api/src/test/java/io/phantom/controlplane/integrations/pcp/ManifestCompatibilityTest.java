package io.phantom.controlplane.integrations.pcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.phantom.connector.manifest.ConservativeManifestPolicyValidator;
import io.phantom.connector.manifest.ExecutionManifestPayload;
import io.phantom.connector.manifest.ExecutionPolicy;
import io.phantom.connector.manifest.InMemoryReplayProtectionCache;
import io.phantom.connector.manifest.ManifestVerificationException;
import io.phantom.connector.manifest.ManifestVerifier;
import io.phantom.connector.manifest.SignedExecutionManifest;
import io.phantom.connector.security.CanonicalJsonSerializer;
import io.phantom.connector.security.Ed25519SignatureVerifier;
import io.phantom.connector.security.InMemoryTrustedPublicKeyProvider;
import io.phantom.controlplane.integrations.pcp.signing.ControlPlaneManifestSigner;
import io.phantom.controlplane.integrations.pcp.signing.ManifestSigningKeyProvider;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Critical cross-module compatibility test: signs a manifest in the control plane
 * and verifies it using the actual connector {@link ManifestVerifier}.
 */
class ManifestCompatibilityTest {

    @Test
    void controlPlaneSignedManifestVerifiesCleanlyInConnectorVerifier() throws Exception {
        KeyPair kp = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        String keyId = "cp-key-compat-1";

        ControlPlaneManifestSigner signer = new ControlPlaneManifestSigner(new ManifestSigningKeyProvider() {
            @Override
            public String currentKeyId() {
                return keyId;
            }

            @Override
            public PrivateKey currentPrivateKey() {
                return kp.getPrivate();
            }
        });

        Instant now = Instant.parse("2026-11-29T00:45:00Z");
        Clock fixedClock = Clock.fixed(now, ZoneOffset.UTC);

        var payload = new ControlPlaneManifestSigner.ManifestPayloadDto(
                "pcp/v1",
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                now.minusSeconds(5),
                now.plusSeconds(300),
                "nonce-compat-1",
                UUID.randomUUID().toString(),
                "a".repeat(40),
                "JAVA_UNIT_TEST",
                "sha256:" + "b".repeat(64),
                new ControlPlaneManifestSigner.ResourceLimitsDto(1000, 1024, 300),
                "ISOLATED",
                List.of("READ_REPO_LOCAL")
        );

        String signedJson = signer.signToJson(payload);

        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        SignedExecutionManifest connectorManifest = mapper.readValue(signedJson, SignedExecutionManifest.class);

        InMemoryTrustedPublicKeyProvider publicKeys = new InMemoryTrustedPublicKeyProvider();
        publicKeys.registerKey(keyId, kp.getPublic());

        ManifestVerifier connectorVerifier = new ManifestVerifier(
                new CanonicalJsonSerializer(),
                new Ed25519SignatureVerifier(),
                publicKeys,
                new ConservativeManifestPolicyValidator(ExecutionPolicy.conservativeDefaults()),
                new InMemoryReplayProtectionCache(fixedClock),
                fixedClock
        );

        ExecutionManifestPayload verified = connectorVerifier.verify(connectorManifest);
        assertThat(verified.jobId()).isEqualTo(payload.jobId());
        assertThat(verified.commitSha()).isEqualTo(payload.commitSha());

        // Expired manifest must still be rejected by connector verifier
        var expiredPayload = new ControlPlaneManifestSigner.ManifestPayloadDto(
                "pcp/v1", UUID.randomUUID(), payload.tenantId(), payload.environmentId(),
                now.minusSeconds(600), now.minusSeconds(10), "nonce-expired",
                payload.repositoryId(), payload.commitSha(), "JAVA_UNIT_TEST",
                payload.runnerImageDigest(), payload.resourceLimits(), "ISOLATED", List.of());
        SignedExecutionManifest expiredManifest = mapper.readValue(
                signer.signToJson(expiredPayload), SignedExecutionManifest.class);

        assertThatThrownBy(() -> connectorVerifier.verify(expiredManifest))
                .isInstanceOf(ManifestVerificationException.class)
                .hasMessageContaining("expired");
    }
}
