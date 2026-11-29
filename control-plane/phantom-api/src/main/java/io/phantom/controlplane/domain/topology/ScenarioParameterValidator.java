package io.phantom.controlplane.domain.topology;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Validates and sanitizes scenario parameters per {@link ScenarioFailureType}.
 * Rejects unsupported parameters, invalid numeric ranges, and executable/secret payloads.
 */
public final class ScenarioParameterValidator {

    private static final Map<ScenarioFailureType, Set<String>> ALLOWED_KEYS = Map.of(
            ScenarioFailureType.POD_FAILURE, Set.of("replicaDrainRatio", "ignoreRedundancy"),
            ScenarioFailureType.NODE_FAILURE, Set.of("includeStorageImpact"),
            ScenarioFailureType.DATABASE_UNAVAILABLE, Set.of("readOnlyFallback"),
            ScenarioFailureType.SERVICE_UNAVAILABLE, Set.of("includeRoutingImpact"),
            ScenarioFailureType.NETWORK_PARTITION, Set.of("peerNodeId", "partitionScope"),
            ScenarioFailureType.INCREASED_LATENCY, Set.of("addedLatencyMs", "timeoutThresholdMs"),
            ScenarioFailureType.STORAGE_UNAVAILABLE, Set.of("mountMode")
    );

    private ScenarioParameterValidator() {
    }

    public static Map<String, String> validateAndNormalize(
            ScenarioFailureType failureType,
            UUID targetNodeId,
            Map<String, String> rawParams
    ) {
        Map<String, String> sanitized = TopologyMetadataSanitizer.sanitize(rawParams, "parameters");
        Set<String> allowed = ALLOWED_KEYS.getOrDefault(failureType, Set.of());
        for (String key : sanitized.keySet()) {
            if (!allowed.contains(key)) {
                throw new IllegalArgumentException(
                        "Unsupported parameter '" + key + "' for failure type " + failureType);
            }
        }

        Map<String, String> normalized = new LinkedHashMap<>(sanitized);
        switch (failureType) {
            case POD_FAILURE -> {
                if (normalized.containsKey("replicaDrainRatio")) {
                    double ratio = parseDouble(normalized.get("replicaDrainRatio"), "replicaDrainRatio");
                    if (ratio < 0.0 || ratio > 1.0) {
                        throw new IllegalArgumentException("replicaDrainRatio must be between 0.0 and 1.0");
                    }
                }
                validateOptionalBoolean(normalized, "ignoreRedundancy");
            }
            case NODE_FAILURE -> validateOptionalBoolean(normalized, "includeStorageImpact");
            case DATABASE_UNAVAILABLE -> validateOptionalBoolean(normalized, "readOnlyFallback");
            case SERVICE_UNAVAILABLE -> validateOptionalBoolean(normalized, "includeRoutingImpact");
            case NETWORK_PARTITION -> {
                String peerRaw = normalized.get("peerNodeId");
                String scopeRaw = normalized.get("partitionScope");
                if ((peerRaw == null || peerRaw.isBlank()) && (scopeRaw == null || scopeRaw.isBlank())) {
                    throw new IllegalArgumentException(
                            "NETWORK_PARTITION requires either peerNodeId or partitionScope");
                }
                if (peerRaw != null && !peerRaw.isBlank()) {
                    UUID peerId;
                    try {
                        peerId = UUID.fromString(peerRaw.trim());
                    } catch (IllegalArgumentException ex) {
                        throw new IllegalArgumentException("peerNodeId must be a valid UUID");
                    }
                    if (peerId.equals(targetNodeId)) {
                        throw new IllegalArgumentException("peerNodeId must differ from targetNodeId");
                    }
                }
                if (scopeRaw != null && !Set.of("INGRESS", "EGRESS", "BIDIRECTIONAL").contains(scopeRaw)) {
                    throw new IllegalArgumentException(
                            "partitionScope must be INGRESS, EGRESS, or BIDIRECTIONAL");
                }
            }
            case INCREASED_LATENCY -> {
                String addedRaw = normalized.get("addedLatencyMs");
                if (addedRaw == null || addedRaw.isBlank()) {
                    throw new IllegalArgumentException("INCREASED_LATENCY requires addedLatencyMs");
                }
                int addedMs = parseInt(addedRaw, "addedLatencyMs");
                if (addedMs < 1 || addedMs > 60_000) {
                    throw new IllegalArgumentException("addedLatencyMs must be between 1 and 60000");
                }
                if (normalized.containsKey("timeoutThresholdMs")) {
                    int threshold = parseInt(normalized.get("timeoutThresholdMs"), "timeoutThresholdMs");
                    if (threshold < 1 || threshold > 120_000) {
                        throw new IllegalArgumentException("timeoutThresholdMs must be between 1 and 120000");
                    }
                }
            }
            case STORAGE_UNAVAILABLE -> {
                String mode = normalized.get("mountMode");
                if (mode != null && !Set.of("READ_WRITE", "READ_ONLY").contains(mode)) {
                    throw new IllegalArgumentException("mountMode must be READ_WRITE or READ_ONLY");
                }
            }
        }
        return Collections.unmodifiableMap(normalized);
    }

    private static void validateOptionalBoolean(Map<String, String> map, String key) {
        if (map.containsKey(key)) {
            String val = map.get(key);
            if (!"true".equalsIgnoreCase(val) && !"false".equalsIgnoreCase(val)) {
                throw new IllegalArgumentException(key + " must be 'true' or 'false'");
            }
        }
    }

    private static double parseDouble(String raw, String field) {
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(field + " must be a valid number");
        }
    }

    private static int parseInt(String raw, String field) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(field + " must be a valid integer");
        }
    }
}
