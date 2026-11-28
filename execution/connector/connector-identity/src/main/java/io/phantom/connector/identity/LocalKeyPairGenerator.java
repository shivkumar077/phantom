package io.phantom.connector.identity;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Generates asymmetric key pairs locally inside the customer environment.
 * Private keys never leave the local connector boundary.
 */
public final class LocalKeyPairGenerator {

    public static final String DEFAULT_ALGORITHM = "Ed25519";

    public KeyPair generateEd25519KeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance(DEFAULT_ALGORITHM);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to generate local Ed25519 key pair", ex);
        }
    }

    public String encodePublicKeyBase64(KeyPair keyPair) {
        return Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded());
    }

    public String computePublicKeyThumbprint(KeyPair keyPair) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(keyPair.getPublic().getEncoded());
            return HexFormat.of().formatHex(hash);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to compute key thumbprint", ex);
        }
    }
}
