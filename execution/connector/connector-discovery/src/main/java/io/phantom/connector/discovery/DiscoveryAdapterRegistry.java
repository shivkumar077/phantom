package io.phantom.connector.discovery;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Registry of available read-only {@link DiscoveryAdapter} implementations.
 * Rejects duplicate registrations and fails closed on unsupported discovery sources.
 */
public final class DiscoveryAdapterRegistry {

    private final Map<DiscoverySource, DiscoveryAdapter> adapters = new EnumMap<>(DiscoverySource.class);

    public DiscoveryAdapterRegistry(List<DiscoveryAdapter> initialAdapters) {
        if (initialAdapters != null) {
            for (DiscoveryAdapter adapter : initialAdapters) {
                register(adapter);
            }
        }
    }

    public synchronized void register(DiscoveryAdapter adapter) {
        Objects.requireNonNull(adapter, "adapter must not be null");
        DiscoverySource source = Objects.requireNonNull(adapter.supportedSource(), "supportedSource must not be null");
        if (adapters.containsKey(source)) {
            throw new IllegalStateException("DiscoveryAdapter already registered for source: " + source);
        }
        adapters.put(source, adapter);
    }

    public synchronized DiscoveryAdapter requireAdapter(DiscoverySource source) {
        Objects.requireNonNull(source, "source must not be null");
        DiscoveryAdapter adapter = adapters.get(source);
        if (adapter == null) {
            throw new UnsupportedDiscoverySourceException(
                    "No DiscoveryAdapter registered for source: " + source);
        }
        return adapter;
    }

    public synchronized boolean supports(DiscoverySource source) {
        return adapters.containsKey(source);
    }

    public static class UnsupportedDiscoverySourceException extends RuntimeException {
        public UnsupportedDiscoverySourceException(String message) {
            super(message);
        }
    }
}
