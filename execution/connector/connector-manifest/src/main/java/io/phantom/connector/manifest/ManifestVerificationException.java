package io.phantom.connector.manifest;

/**
 * Thrown when a signed execution manifest fails structural, cryptographic, replay, or policy checks.
 */
public class ManifestVerificationException extends RuntimeException {

    public ManifestVerificationException(String message) {
        super(message);
    }
}
