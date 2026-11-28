package io.phantom.connector.identity;

import java.security.KeyPair;
import java.util.Optional;

/**
 * Abstraction for storing and retrieving local connector credentials (key pairs, certificates)
 * inside the customer environment.
 */
public interface CredentialStore {

    void storeKeyPair(ConnectorIdentity identity, KeyPair keyPair);

    Optional<KeyPair> loadKeyPair(ConnectorIdentity identity);

    void storeCertificateChainPem(ConnectorIdentity identity, String certificateChainPem);

    Optional<String> loadCertificateChainPem(ConnectorIdentity identity);
}
