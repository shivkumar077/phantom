package io.phantom.controlplane.integrations.github.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;

/**
 * Externalized configuration for the PHANTOM GitHub App integration.
 * Secrets and private keys must be injected via environment variables or a secret manager.
 */
@ConfigurationProperties(prefix = "phantom.github")
public record GitHubAppProperties(
        String appId,
        String privateKeyPem,
        String webhookSecret,
        URI apiBaseUrl,
        int maxWebhookPayloadBytes,
        long tokenSkewSeconds
) {
    public GitHubAppProperties {
        if (apiBaseUrl == null) {
            apiBaseUrl = URI.create("https://api.github.com");
        }
        if (maxWebhookPayloadBytes <= 0) {
            maxWebhookPayloadBytes = 1_048_576;
        }
        if (tokenSkewSeconds < 0) {
            tokenSkewSeconds = 60;
        }
    }
}
