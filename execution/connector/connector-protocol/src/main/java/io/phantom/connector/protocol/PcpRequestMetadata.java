package io.phantom.connector.protocol;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

/**
 * Common request metadata envelope for all PCP v1 operations.
 */
public record PcpRequestMetadata(
        @NotBlank String protocolVersion,
        @NotNull UUID requestId,
        @NotNull UUID connectorId,
        @NotNull UUID tenantId,
        @NotNull UUID environmentId,
        @NotNull Instant timestamp,
        @NotBlank String correlationId
) {
    public static PcpRequestMetadata create(
            UUID connectorId,
            UUID tenantId,
            UUID environmentId,
            String correlationId
    ) {
        return new PcpRequestMetadata(
                PcpProtocol.VERSION,
                UUID.randomUUID(),
                connectorId,
                tenantId,
                environmentId,
                Instant.now(),
                correlationId
        );
    }
}
