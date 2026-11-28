package io.phantom.connector.discovery;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Source-independent normalized infrastructure observation produced inside the customer's network.
 */
public record NormalizedObservation(
        String resourceIdentifier,
        String resourceType,
        String displayName,
        String provider,
        String region,
        String availabilityZone,
        String observedLifecycleState,
        Map<String, String> sanitizedLabels,
        Map<String, String> sanitizedMetadata,
        Instant observedAt,
        String sourceFingerprint,
        ObservationProvenance provenance,
        BigDecimal confidence,
        UUID discoveryId,
        String observationKey
) {
    public NormalizedObservation {
        if (resourceIdentifier == null || resourceIdentifier.isBlank()) {
            throw new IllegalArgumentException("resourceIdentifier must not be blank");
        }
        resourceIdentifier = resourceIdentifier.trim();
        if (resourceType == null || resourceType.isBlank()) {
            throw new IllegalArgumentException("resourceType must not be blank");
        }
        resourceType = resourceType.trim();
        displayName = (displayName == null || displayName.isBlank()) ? resourceIdentifier : displayName.trim();
        provider = (provider == null || provider.isBlank()) ? "UNKNOWN" : provider.trim();
        region = (region == null || region.isBlank()) ? null : region.trim();
        availabilityZone = (availabilityZone == null || availabilityZone.isBlank()) ? null : availabilityZone.trim();
        observedLifecycleState = (observedLifecycleState == null || observedLifecycleState.isBlank())
                ? "UNKNOWN" : observedLifecycleState.trim();
        sanitizedLabels = ObservationMetadataFilter.filterSensitiveEntries(sanitizedLabels, "labels");
        sanitizedMetadata = ObservationMetadataFilter.filterSensitiveEntries(sanitizedMetadata, "metadata");
        observedAt = Objects.requireNonNull(observedAt, "observedAt must not be null");
        sourceFingerprint = (sourceFingerprint == null || sourceFingerprint.isBlank())
                ? null : sourceFingerprint.trim();
        provenance = Objects.requireNonNull(provenance, "provenance must not be null");
        Objects.requireNonNull(confidence, "confidence must not be null");
        if (confidence.compareTo(BigDecimal.ZERO) < 0 || confidence.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("confidence must be between 0.0 and 1.0");
        }
        discoveryId = Objects.requireNonNull(discoveryId, "discoveryId must not be null");
        if (observationKey == null || observationKey.isBlank()) {
            observationKey = computeObservationKey(resourceIdentifier, sourceFingerprint, observedAt);
        }
    }

    public static String computeObservationKey(
            String resourceIdentifier,
            String sourceFingerprint,
            Instant observedAt
    ) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(resourceIdentifier.getBytes(StandardCharsets.UTF_8));
            md.update((byte) '|');
            String basis = sourceFingerprint != null ? sourceFingerprint : observedAt.toString();
            md.update(basis.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
