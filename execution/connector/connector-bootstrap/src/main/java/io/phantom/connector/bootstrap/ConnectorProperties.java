package io.phantom.connector.bootstrap;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;

/**
 * Externalized configuration for the PHANTOM customer-side Java connector.
 */
@ConfigurationProperties(prefix = "phantom.connector")
public record ConnectorProperties(
        URI controlPlaneUrl,
        String connectorVersion,
        Duration heartbeatInterval,
        Duration connectTimeout,
        Duration requestTimeout,
        int maxRetries,
        Duration initialBackoff
) {
    public ConnectorProperties {
        if (controlPlaneUrl == null) {
            controlPlaneUrl = URI.create("https://api.phantom.local");
        }
        if (connectorVersion == null || connectorVersion.isBlank()) {
            connectorVersion = "0.1.0-SNAPSHOT";
        }
        if (heartbeatInterval == null) {
            heartbeatInterval = Duration.ofSeconds(30);
        }
        if (connectTimeout == null) {
            connectTimeout = Duration.ofSeconds(5);
        }
        if (requestTimeout == null) {
            requestTimeout = Duration.ofSeconds(15);
        }
        if (maxRetries < 0) {
            maxRetries = 3;
        }
        if (initialBackoff == null) {
            initialBackoff = Duration.ofMillis(250);
        }
    }
}
