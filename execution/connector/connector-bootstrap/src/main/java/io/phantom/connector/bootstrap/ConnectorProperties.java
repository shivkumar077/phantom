package io.phantom.connector.bootstrap;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Set;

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
        Duration initialBackoff,
        KubernetesDiscoveryProperties kubernetesDiscovery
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
        if (kubernetesDiscovery == null) {
            kubernetesDiscovery = new KubernetesDiscoveryProperties(
                    false, null, Set.of(), Duration.ofSeconds(60), Duration.ofSeconds(10),
                    5000, 100, 4, 3, Duration.ofMillis(250), 200);
        }
    }

    public record KubernetesDiscoveryProperties(
            boolean enabled,
            Path kubeconfigPath,
            Set<String> namespaceAllowlist,
            Duration discoveryTimeout,
            Duration apiRequestTimeout,
            int maxResources,
            int batchSize,
            int concurrencyLimit,
            int maxRetries,
            Duration initialBackoff,
            int pageSize
    ) {
        public KubernetesDiscoveryProperties {
            namespaceAllowlist = namespaceAllowlist == null ? Set.of() : Set.copyOf(namespaceAllowlist);
            if (discoveryTimeout == null) {
                discoveryTimeout = Duration.ofSeconds(60);
            }
            if (apiRequestTimeout == null) {
                apiRequestTimeout = Duration.ofSeconds(10);
            }
            if (maxResources <= 0) {
                maxResources = 5000;
            }
            if (batchSize <= 0 || batchSize > 100) {
                batchSize = 100;
            }
            if (concurrencyLimit <= 0 || concurrencyLimit > 16) {
                concurrencyLimit = 4;
            }
            if (maxRetries < 0 || maxRetries > 5) {
                maxRetries = 3;
            }
            if (initialBackoff == null) {
                initialBackoff = Duration.ofMillis(250);
            }
            if (pageSize <= 0 || pageSize > 500) {
                pageSize = 200;
            }
        }
    }
}
