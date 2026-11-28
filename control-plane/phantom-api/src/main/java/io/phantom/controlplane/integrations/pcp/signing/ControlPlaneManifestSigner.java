package io.phantom.controlplane.integrations.pcp.signing;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * Signs execution manifest payloads using Ed25519 over canonical UTF-8 JSON bytes
 * matching the connector's {@code CanonicalJsonSerializer}.
 */
@Component
public class ControlPlaneManifestSigner {

    private final ManifestSigningKeyProvider keyProvider;
    private final ObjectMapper canonicalMapper;

    public ControlPlaneManifestSigner(ManifestSigningKeyProvider keyProvider) {
        this.keyProvider = keyProvider;
        this.canonicalMapper = JsonMapper.builder()
                .addModule(new JavaTimeModule())
                .configure(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY, true)
                .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
                .configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false)
                .configure(SerializationFeature.INDENT_OUTPUT, false)
                .build();
    }

    public record ResourceLimitsDto(int cpuMillicores, int memoryMb, int maxDurationSeconds) {
    }

    public record ManifestPayloadDto(
            String protocolVersion,
            UUID jobId,
            UUID tenantId,
            UUID environmentId,
            Instant issuedAt,
            Instant expiresAt,
            String nonce,
            String repositoryId,
            String commitSha,
            String executionProfile,
            String runnerImageDigest,
            ResourceLimitsDto resourceLimits,
            String networkPolicyProfile,
            List<String> permissions
    ) {
    }

    public record SignedManifestDto(
            ManifestPayloadDto payload,
            String keyId,
            String signatureBase64
    ) {
    }

    public SignedManifestDto sign(ManifestPayloadDto payload) {
        byte[] canonicalBytes = toCanonicalBytes(payload);
        try {
            Signature signature = Signature.getInstance("Ed25519");
            signature.initSign(keyProvider.currentPrivateKey());
            signature.update(canonicalBytes);
            String sigBase64 = Base64.getEncoder().encodeToString(signature.sign());
            return new SignedManifestDto(payload, keyProvider.currentKeyId(), sigBase64);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to sign execution manifest", ex);
        }
    }

    public String signToJson(ManifestPayloadDto payload) {
        try {
            return canonicalMapper.writeValueAsString(sign(payload));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize signed manifest", ex);
        }
    }

    private byte[] toCanonicalBytes(Object value) {
        try {
            return canonicalMapper.writeValueAsString(value).getBytes(StandardCharsets.UTF_8);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize manifest to canonical JSON", ex);
        }
    }
}
