package io.phantom.connector.protocol;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

/**
 * PCP v1 enrollment contracts (POST /pcp/v1/enroll).
 */
public final class EnrollContracts {

    private EnrollContracts() {
    }

    public record EnrollRequest(
            @NotNull @Valid PcpRequestMetadata metadata,
            @NotBlank String enrollmentToken,
            @NotBlank String keyAlgorithm,
            @NotBlank String publicKeyBase64,
            @NotBlank String connectorVersion
    ) {
    }

    public record EnrollResponse(
            String protocolVersion,
            UUID connectorId,
            UUID tenantId,
            UUID environmentId,
            String certificateChainPem,
            Instant certificateExpiresAt,
            String controlPlaneKeyId,
            String controlPlanePublicKeyBase64
    ) {
    }
}
