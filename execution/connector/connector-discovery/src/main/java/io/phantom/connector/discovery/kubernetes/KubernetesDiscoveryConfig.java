package io.phantom.connector.discovery.kubernetes;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Collections;
import java.util.Set;

/**
 * Customer-local configuration for read-only Kubernetes discovery.
 * Credentials (kubeconfig paths or in-cluster tokens) never leave customer infrastructure.
 */
public record KubernetesDiscoveryConfig(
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
    public KubernetesDiscoveryConfig {
        namespaceAllowlist = namespaceAllowlist == null
                ? Collections.emptySet()
                : Collections.unmodifiableSet(Set.copyOf(namespaceAllowlist));
        if (discoveryTimeout == null || discoveryTimeout.isNegative() || discoveryTimeout.isZero()) {
            discoveryTimeout = Duration.ofSeconds(60);
        }
        if (apiRequestTimeout == null || apiRequestTimeout.isNegative() || apiRequestTimeout.isZero()) {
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
        if (initialBackoff == null || initialBackoff.isNegative()) {
            initialBackoff = Duration.ofMillis(250);
        }
        if (pageSize <= 0 || pageSize > 500) {
            pageSize = 200;
        }
    }

    public static KubernetesDiscoveryConfig defaults() {
        return new KubernetesDiscoveryConfig(
                false, null, Set.of(), Duration.ofSeconds(60), Duration.ofSeconds(10),
                5000, 100, 4, 3, Duration.ofMillis(250), 200);
    }

    @Override
    public String toString() {
        return "KubernetesDiscoveryConfig[enabled=" + enabled
                + ", kubeconfigConfigured=" + (kubeconfigPath != null)
                + ", namespaceAllowlistSize=" + namespaceAllowlist.size()
                + ", maxResources=" + maxResources
                + ", pageSize=" + pageSize + "]";
    }
}
