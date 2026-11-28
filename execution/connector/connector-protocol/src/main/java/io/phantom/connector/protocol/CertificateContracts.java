package io.phantom.connector.protocol;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * PCP v1 certificate renewal contracts (POST /pcp/v1/certificates/renew).
 */
public final class CertificateContracts {

    private CertificateContracts() {
    }

    public record RenewCertificateRequest(
            @NotNull @Valid PcpRequestMetadata metadata,
            @NotBlank String currentCertificateThumbprint,
            @NotBlank String publicKeyBase64
    ) {
    }

    public record RenewCertificateResponse(
            String protocolVersion,
            String certificateChainPem,
            Instant expiresAt
    ) {
    }
}
