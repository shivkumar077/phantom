package io.phantom.connector.protocol;

/**
 * Exception thrown when outbound PCP v1 communication with the control plane fails.
 */
public class ControlPlaneClientException extends RuntimeException {

    private final int statusCode;
    private final boolean retryable;

    public ControlPlaneClientException(String message, int statusCode, boolean retryable) {
        super(message);
        this.statusCode = statusCode;
        this.retryable = retryable;
    }

    public ControlPlaneClientException(String message, Throwable cause, boolean retryable) {
        super(message, cause);
        this.statusCode = 0;
        this.retryable = retryable;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public boolean isRetryable() {
        return retryable;
    }
}
