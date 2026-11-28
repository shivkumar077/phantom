package io.phantom.connector.manifest;

import io.phantom.connector.protocol.PcpProtocol;
import io.phantom.connector.security.CanonicalJsonSerializer;
import io.phantom.connector.security.Ed25519SignatureVerifier;
import io.phantom.connector.security.InMemoryTrustedPublicKeyProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ManifestVerifierTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-11-29T00:00:00Z");
    private static final String KEY_ID = "cp-key-2026-11";

    private KeyPair signingKeyPair;
    private CanonicalJsonSerializer canonicalSerializer;
    private ManifestVerifier verifier;

    @BeforeEach
    void setUp() throws Exception {
        signingKeyPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        canonicalSerializer = new CanonicalJsonSerializer();
        InMemoryTrustedPublicKeyProvider keyProvider = new InMemoryTrustedPublicKeyProvider();
        keyProvider.registerKey(KEY_ID, signingKeyPair.getPublic());

        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        verifier = new ManifestVerifier(
                canonicalSerializer,
                new Ed25519SignatureVerifier(),
                keyProvider,
                new ConservativeManifestPolicyValidator(ExecutionPolicy.conservativeDefaults()),
                new InMemoryReplayProtectionCache(fixedClock),
                fixedClock
        );
    }

    @Test
    void verifiesValidSignedManifest() throws Exception {
        ExecutionManifestPayload payload = validPayload(FIXED_NOW.plusSeconds(300), "JAVA_UNIT_TEST", 2000);
        SignedExecutionManifest signed = sign(payload);

        ExecutionManifestPayload verified = verifier.verify(signed);
        assertThat(verified.jobId()).isEqualTo(payload.jobId());
    }

    @Test
    void rejectsInvalidSignature() throws Exception {
        ExecutionManifestPayload payload = validPayload(FIXED_NOW.plusSeconds(300), "JAVA_UNIT_TEST", 2000);
        SignedExecutionManifest tampered = new SignedExecutionManifest(
                payload, KEY_ID, Base64.getEncoder().encodeToString(new byte[64]));

        assertThatThrownBy(() -> verifier.verify(tampered))
                .isInstanceOf(ManifestVerificationException.class)
                .hasMessageContaining("Invalid Ed25519");
    }

    @Test
    void rejectsExpiredManifest() throws Exception {
        ExecutionManifestPayload expired = validPayload(FIXED_NOW.minusSeconds(10), "JAVA_UNIT_TEST", 2000);
        SignedExecutionManifest signed = sign(expired);

        assertThatThrownBy(() -> verifier.verify(signed))
                .isInstanceOf(ManifestVerificationException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void rejectsUnsupportedExecutionProfile() throws Exception {
        ExecutionManifestPayload payload = validPayload(FIXED_NOW.plusSeconds(300), "ARBITRARY_SHELL", 2000);
        SignedExecutionManifest signed = sign(payload);

        assertThatThrownBy(() -> verifier.verify(signed))
                .isInstanceOf(ManifestVerificationException.class)
                .hasMessageContaining("Unsupported execution profile");
    }

    @Test
    void rejectsExcessiveResourceLimits() throws Exception {
        ExecutionManifestPayload payload = validPayload(FIXED_NOW.plusSeconds(300), "JAVA_UNIT_TEST", 32000);
        SignedExecutionManifest signed = sign(payload);

        assertThatThrownBy(() -> verifier.verify(signed))
                .isInstanceOf(ManifestVerificationException.class)
                .hasMessageContaining("CPU limit exceeds");
    }

    private ExecutionManifestPayload validPayload(Instant expiresAt, String profile, int cpuMillicores) {
        return new ExecutionManifestPayload(
                PcpProtocol.VERSION,
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                FIXED_NOW.minusSeconds(5),
                expiresAt,
                "nonce-123456",
                "repo-payments-core",
                "a".repeat(40),
                profile,
                "sha256:" + "b".repeat(64),
                new ResourceLimits(cpuMillicores, 2048, 300),
                "ISOLATED",
                List.of("READ_REPO_LOCAL")
        );
    }

    private SignedExecutionManifest sign(ExecutionManifestPayload payload) throws Exception {
        byte[] canonical = canonicalSerializer.toCanonicalBytes(payload);
        Signature sig = Signature.getInstance("Ed25519");
        sig.initSign(signingKeyPair.getPrivate());
        sig.update(canonical);
        return new SignedExecutionManifest(
                payload, KEY_ID, Base64.getEncoder().encodeToString(sig.sign()));
    }
}
