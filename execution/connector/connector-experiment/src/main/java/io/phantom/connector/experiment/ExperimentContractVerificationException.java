package io.phantom.connector.experiment;

/**
 * Raised when an experiment execution contract fails cryptographic, structural, replay, or scope verification.
 */
public final class ExperimentContractVerificationException extends RuntimeException {

    public ExperimentContractVerificationException(String message) {
        super(message);
    }

    public ExperimentContractVerificationException(String message, Throwable cause) {
        super(message, cause);
    }
}
