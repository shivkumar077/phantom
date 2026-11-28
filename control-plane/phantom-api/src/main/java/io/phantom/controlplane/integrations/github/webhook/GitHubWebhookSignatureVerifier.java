package io.phantom.controlplane.integrations.github.webhook;

import io.phantom.controlplane.integrations.github.config.GitHubAppProperties;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Verifies GitHub webhook HMAC-SHA256 signatures using constant-time comparison.
 */
@Component
public class GitHubWebhookSignatureVerifier {

    private static final String SIGNATURE_PREFIX = "sha256=";
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final GitHubAppProperties properties;

    public GitHubWebhookSignatureVerifier(GitHubAppProperties properties) {
        this.properties = properties;
    }

    public boolean isValid(byte[] rawPayload, String signatureHeader) {
        String secret = properties.webhookSecret();
        if (secret == null || secret.isBlank() || rawPayload == null) {
            return false;
        }
        if (signatureHeader == null || !signatureHeader.startsWith(SIGNATURE_PREFIX)) {
            return false;
        }

        String providedHex = signatureHeader.substring(SIGNATURE_PREFIX.length());
        if (providedHex.length() != 64) {
            return false;
        }

        byte[] providedBytes;
        try {
            providedBytes = HexFormat.of().parseHex(providedHex);
        } catch (IllegalArgumentException ex) {
            return false;
        }

        byte[] expectedBytes = computeHmacSha256(secret, rawPayload);
        return MessageDigest.isEqual(expectedBytes, providedBytes);
    }

    private byte[] computeHmacSha256(String secret, byte[] payload) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            return mac.doFinal(payload);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to compute HMAC-SHA256 signature", ex);
        }
    }
}
