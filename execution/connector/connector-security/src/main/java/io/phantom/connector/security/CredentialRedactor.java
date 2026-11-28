package io.phantom.connector.security;

import java.util.regex.Pattern;

/**
 * Redacts sensitive credential material (tokens, private keys, certificates) before logging.
 */
public final class CredentialRedactor {

    private static final Pattern PEM_PRIVATE_KEY = Pattern.compile(
            "-----BEGIN [A-Z ]*PRIVATE KEY-----[\\s\\S]*?-----END [A-Z ]*PRIVATE KEY-----");
    private static final Pattern BEARER_TOKEN = Pattern.compile(
            "(?i)(Bearer\\s+)[A-Za-z0-9\\-._~+/]+=*");
    private static final String REDACTED = "[REDACTED]";

    private CredentialRedactor() {
    }

    public static String redact(String input) {
        if (input == null) {
            return null;
        }
        String sanitized = PEM_PRIVATE_KEY.matcher(input).replaceAll(REDACTED);
        return BEARER_TOKEN.matcher(sanitized).replaceAll("$1" + REDACTED);
    }

    public static String maskToken(String token) {
        if (token == null || token.isBlank()) {
            return REDACTED;
        }
        if (token.length() <= 6) {
            return REDACTED;
        }
        return token.substring(0, 2) + "***" + token.substring(token.length() - 2);
    }
}
