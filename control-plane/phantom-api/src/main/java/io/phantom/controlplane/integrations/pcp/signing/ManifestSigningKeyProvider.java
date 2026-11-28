package io.phantom.controlplane.integrations.pcp.signing;

import java.security.PrivateKey;

/**
 * Provides the Ed25519 private signing key and keyId for control-plane manifest issuance.
 */
public interface ManifestSigningKeyProvider {

    String currentKeyId();

    PrivateKey currentPrivateKey();
}
