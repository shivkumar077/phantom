package io.phantom.connector.security;

import java.security.PublicKey;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe in-memory trusted public key store keyed by key ID.
 */
public final class InMemoryTrustedPublicKeyProvider implements TrustedPublicKeyProvider {

    private final Map<String, PublicKey> keys = new ConcurrentHashMap<>();

    public InMemoryTrustedPublicKeyProvider() {
    }

    public InMemoryTrustedPublicKeyProvider(Map<String, PublicKey> initialKeys) {
        if (initialKeys != null) {
            initialKeys.forEach(this::registerKey);
        }
    }

    public void registerKey(String keyId, PublicKey publicKey) {
        Objects.requireNonNull(keyId, "keyId must not be null");
        Objects.requireNonNull(publicKey, "publicKey must not be null");
        if (keyId.isBlank()) {
            throw new IllegalArgumentException("keyId must not be blank");
        }
        keys.put(keyId, publicKey);
    }

    @Override
    public Optional<PublicKey> findPublicKey(String keyId) {
        if (keyId == null || keyId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(keys.get(keyId));
    }
}
