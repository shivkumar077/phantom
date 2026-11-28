package io.phantom.connector.discovery;

import io.phantom.connector.security.CredentialRedactor;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Customer-side filter that removes or rejects sensitive metadata before any observation
 * leaves the customer's network perimeter.
 */
public final class ObservationMetadataFilter {

    public static final int MAX_ENTRIES = 32;
    public static final int MAX_KEY_LENGTH = 64;
    public static final int MAX_VALUE_LENGTH = 512;

    private static final Pattern SAFE_KEY_PATTERN = Pattern.compile("^[a-zA-Z0-9._:/-]{1,64}$");

    private static final List<String> SENSITIVE_KEY_TOKENS = List.of(
            "password", "passwd", "secret", "token", "api_key", "apikey",
            "private_key", "privatekey", "credential", "connection_string",
            "connectionstring", "dsn", "authorization", "auth_header", "cookie",
            "kubeconfig", "tls_key", "signing_key"
    );

    private static final List<Pattern> SENSITIVE_VALUE_PATTERNS = List.of(
            Pattern.compile("(?i)(jdbc:|postgres(ql)?://|mysql://|mongodb(\\+srv)?://|redis://|amqp://)"),
            Pattern.compile("-----BEGIN\\s+[A-Z ]*PRIVATE KEY-----"),
            Pattern.compile("(?i)\\b(bearer\\s+[a-z0-9._-]+|ghp_[a-z0-9]+|akia[0-9a-z]{16})\\b")
    );

    private ObservationMetadataFilter() {
    }

    /**
     * Filters sensitive keys/values out of metadata or labels on the connector side.
     * Sensitive entries are dropped (fail-safe) rather than transmitted to PHANTOM SaaS.
     */
    public static Map<String, String> filterSensitiveEntries(Map<String, String> raw, String fieldName) {
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> filtered = new TreeMap<>();
        for (Map.Entry<String, String> entry : raw.entrySet()) {
            if (filtered.size() >= MAX_ENTRIES) {
                break;
            }
            String key = entry.getKey();
            String value = entry.getValue();
            if (key == null || key.isBlank() || value == null) {
                continue;
            }
            String trimmedKey = key.trim();
            if (trimmedKey.length() > MAX_KEY_LENGTH || !SAFE_KEY_PATTERN.matcher(trimmedKey).matches()) {
                continue;
            }
            if (isSensitiveKey(trimmedKey) || isSensitiveValue(value)) {
                continue;
            }
            String trimmedValue = CredentialRedactor.redact(value.trim());
            if (trimmedValue.length() > MAX_VALUE_LENGTH) {
                trimmedValue = trimmedValue.substring(0, MAX_VALUE_LENGTH);
            }
            filtered.put(trimmedKey, trimmedValue);
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(filtered));
    }

    public static String sanitizeDiagnostic(String message) {
        if (message == null || message.isBlank()) {
            return null;
        }
        String redacted = CredentialRedactor.redact(message.trim());
        for (Pattern pattern : SENSITIVE_VALUE_PATTERNS) {
            redacted = pattern.matcher(redacted).replaceAll("[REDACTED]");
        }
        return redacted.length() > 512 ? redacted.substring(0, 512) : redacted;
    }

    private static boolean isSensitiveKey(String key) {
        String lower = key.toLowerCase(Locale.ROOT);
        for (String token : SENSITIVE_KEY_TOKENS) {
            if (lower.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSensitiveValue(String value) {
        for (Pattern pattern : SENSITIVE_VALUE_PATTERNS) {
            if (pattern.matcher(value).find()) {
                return true;
            }
        }
        return false;
    }
}
