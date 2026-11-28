package io.phantom.controlplane.domain.topology;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Validates and sanitizes structured key-value metadata and labels for Digital Twin entities.
 * Fails closed if secrets, credentials, private keys, or sensitive connection strings are detected.
 */
public final class TopologyMetadataSanitizer {

    public static final int MAX_ENTRIES = 32;
    public static final int MAX_KEY_LENGTH = 64;
    public static final int MAX_VALUE_LENGTH = 512;

    private static final Pattern SAFE_KEY_PATTERN = Pattern.compile("^[a-zA-Z0-9._:/-]{1,64}$");

    private static final List<String> FORBIDDEN_KEY_TOKENS = List.of(
            "password", "passwd", "secret", "token", "api_key", "apikey",
            "private_key", "privatekey", "credential", "connection_string",
            "connectionstring", "dsn", "authorization", "auth_header", "cookie"
    );

    private static final List<Pattern> FORBIDDEN_VALUE_PATTERNS = List.of(
            Pattern.compile("(?i)(jdbc:|postgres(ql)?://|mysql://|mongodb(\\+srv)?://|redis://|amqp://)"),
            Pattern.compile("-----BEGIN\\s+[A-Z ]*PRIVATE KEY-----"),
            Pattern.compile("(?i)\\b(bearer\\s+[a-z0-9._-]+|ghp_[a-z0-9]+|akia[0-9a-z]{16})\\b")
    );

    private TopologyMetadataSanitizer() {
    }

    /**
     * Validates and normalizes a flat key-value metadata or label map.
     *
     * @param input raw metadata map (may be null)
     * @param fieldName logical field name for error messages
     * @return immutable, sorted map safe for persistence
     */
    public static Map<String, String> sanitize(Map<String, String> input, String fieldName) {
        if (input == null || input.isEmpty()) {
            return Collections.emptyMap();
        }
        if (input.size() > MAX_ENTRIES) {
            throw new IllegalArgumentException(
                    fieldName + " exceeds maximum allowed entries (" + MAX_ENTRIES + ")");
        }

        Map<String, String> sorted = new TreeMap<>();
        for (Map.Entry<String, String> entry : input.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (key == null || key.isBlank()) {
                throw new IllegalArgumentException(fieldName + " contains blank key");
            }
            String trimmedKey = key.trim();
            if (trimmedKey.length() > MAX_KEY_LENGTH || !SAFE_KEY_PATTERN.matcher(trimmedKey).matches()) {
                throw new IllegalArgumentException(
                        fieldName + " contains invalid key format: " + trimmedKey);
            }
            String lowerKey = trimmedKey.toLowerCase(Locale.ROOT);
            for (String forbidden : FORBIDDEN_KEY_TOKENS) {
                if (lowerKey.contains(forbidden)) {
                    throw new IllegalArgumentException(
                            fieldName + " key '" + trimmedKey + "' is rejected by secret-hygiene policy");
                }
            }
            if (value == null) {
                throw new IllegalArgumentException(fieldName + " contains null value for key: " + trimmedKey);
            }
            String trimmedValue = value.trim();
            if (trimmedValue.length() > MAX_VALUE_LENGTH) {
                throw new IllegalArgumentException(
                        fieldName + " value for key '" + trimmedKey + "' exceeds max length " + MAX_VALUE_LENGTH);
            }
            for (Pattern pattern : FORBIDDEN_VALUE_PATTERNS) {
                if (pattern.matcher(trimmedValue).find()) {
                    throw new IllegalArgumentException(
                            fieldName + " value for key '" + trimmedKey + "' is rejected by secret-hygiene policy");
                }
            }
            sorted.put(trimmedKey, trimmedValue);
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(sorted));
    }

    /**
     * Computes a deterministic SHA-256 hex digest of sanitized metadata for snapshot deduplication.
     */
    public static String digest(Map<String, String> sanitizedMetadata) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            if (sanitizedMetadata != null && !sanitizedMetadata.isEmpty()) {
                Map<String, String> sorted = new TreeMap<>(sanitizedMetadata);
                for (Map.Entry<String, String> entry : sorted.entrySet()) {
                    md.update(entry.getKey().getBytes(StandardCharsets.UTF_8));
                    md.update((byte) '=');
                    md.update(entry.getValue().getBytes(StandardCharsets.UTF_8));
                    md.update((byte) '\n');
                }
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }
}
