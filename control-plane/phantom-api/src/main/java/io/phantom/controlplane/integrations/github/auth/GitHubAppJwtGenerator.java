package io.phantom.controlplane.integrations.github.auth;

import io.phantom.controlplane.integrations.github.config.GitHubAppProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;

/**
 * Generates short-lived RS256 JWTs for authenticating as the PHANTOM GitHub App.
 * Private keys are never logged.
 */
@Component
public class GitHubAppJwtGenerator {

    private static final String JWT_HEADER_JSON = "{\"alg\":\"RS256\",\"typ\":\"JWT\"}";

    private final GitHubAppProperties properties;
    private final Clock clock;

    @Autowired
    public GitHubAppJwtGenerator(GitHubAppProperties properties) {
        this(properties, Clock.systemUTC());
    }

    GitHubAppJwtGenerator(GitHubAppProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public String generateAppJwt() {
        if (properties.appId() == null || properties.appId().isBlank()) {
            throw new IllegalStateException("PHANTOM_GITHUB_APP_ID is not configured");
        }
        if (properties.privateKeyPem() == null || properties.privateKeyPem().isBlank()) {
            throw new IllegalStateException("PHANTOM_GITHUB_PRIVATE_KEY_PEM is not configured");
        }

        Instant now = Instant.now(clock);
        long iat = now.minusSeconds(60).getEpochSecond();
        long exp = now.plusSeconds(540).getEpochSecond(); // <= 10 minutes per GitHub spec

        String header = base64Url(JWT_HEADER_JSON.getBytes(StandardCharsets.UTF_8));
        String payloadJson = "{\"iat\":" + iat + ",\"exp\":" + exp
                + ",\"iss\":\"" + properties.appId().trim() + "\"}";
        String payload = base64Url(payloadJson.getBytes(StandardCharsets.UTF_8));
        String signingInput = header + "." + payload;

        try {
            PrivateKey privateKey = parsePkcs8PrivateKey(properties.privateKeyPem());
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(privateKey);
            signature.update(signingInput.getBytes(StandardCharsets.UTF_8));
            String sig = base64Url(signature.sign());
            return signingInput + "." + sig;
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to sign GitHub App JWT", ex);
        }
    }

    private PrivateKey parsePkcs8PrivateKey(String pem) throws GeneralSecurityException {
        String normalized = pem
                .replace("\\n", "\n")
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s+", "");
        byte[] der = Base64.getDecoder().decode(normalized);
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    private static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
