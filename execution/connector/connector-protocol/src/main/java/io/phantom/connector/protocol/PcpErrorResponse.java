package io.phantom.connector.protocol;

import java.time.Instant;
import java.util.UUID;

/**
 * Structured error payload returned by the control plane on PCP v1 failures.
 */
public record PcpErrorResponse(
        String protocolVersion,
        String errorCode,
        String message,
        UUID requestId,
        String correlationId,
        Instant timestamp,
        boolean retryable
) {
}
