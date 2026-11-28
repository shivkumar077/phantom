package io.phantom.connector.security;

import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.security.Signature;
import java.util.Base64;
import java.util.Objects;

/**
 * Verifies Ed25519 digital signatures over canonical payload bytes.
 */
public final class Ed25519SignatureVerifier {

    private static final String ALGORITHM = "Ed25519";

    public boolean verify(byte[] canonicalPayload, String signatureBase64, PublicKey publicKey) {
        Objects.requireNonNull(canonicalPayload, "canonicalPayload must not be null");
        Objects.requireNonNull(publicKey, "publicKey must not be null");
        if (signatureBase64 == null || signatureBase64.isBlank()) {
            return false;
        }
        final byte[] signatureBytes;
        try {
            signatureBytes = Base64.getDecoder().decode(signatureBase64);
        } catch (IllegalArgumentException ex) {
            return false;
        }

        try {
            Signature verifier = Signature.getInstance(ALGORITHM);
            verifier.initVerify(publicKey);
            verifier.update(canonicalPayload);
            return verifier.verify(signatureBytes);
        } catch (GeneralSecurityException ex) {
            return false;
        }
    }
}
