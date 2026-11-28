package io.phantom.connector.identity;

import java.security.KeyPair;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Development-only in-memory credential store.
 * NOT suitable for production use; production deployments must use an OS/KMS-backed keystore.
 */
public final class DevelopmentInMemoryCredentialStore implements CredentialStore {

    private final Map<UUID, KeyPair> keyPairs = new ConcurrentHashMap<>();
    private final Map<UUID, String> certificates = new ConcurrentHashMap<>();

    @Override
    public void storeKeyPair(ConnectorIdentity identity, KeyPair keyPair) {
        Objects.requireNonNull(identity, "identity must not be null");
        Objects.requireNonNull(keyPair, "keyPair must not be null");
        keyPairs.put(identity.connectorId(), keyPair);
    }

    @Override
    public Optional<KeyPair> loadKeyPair(ConnectorIdentity identity) {
        Objects.requireNonNull(identity, "identity must not be null");
        return Optional.ofNullable(keyPairs.get(identity.connectorId()));
    }

    @Override
    public void storeCertificateChainPem(ConnectorIdentity identity, String certificateChainPem) {
        Objects.requireNonNull(identity, "identity must not be null");
        Objects.requireNonNull(certificateChainPem, "certificateChainPem must not be null");
        certificates.put(identity.connectorId(), certificateChainPem);
    }

    @Override
    public Optional<String> loadCertificateChainPem(ConnectorIdentity identity) {
        Objects.requireNonNull(identity, "identity must not be null");
        return Optional.ofNullable(certificates.get(identity.connectorId()));
    }
}
