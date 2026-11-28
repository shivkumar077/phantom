package io.phantom.connector.security;

import java.security.PublicKey;
import java.util.Optional;

/**
 * Resolves trusted control-plane signing public keys by key identifier to support key rotation.
 */
public interface TrustedPublicKeyProvider {

    Optional<PublicKey> findPublicKey(String keyId);
}
