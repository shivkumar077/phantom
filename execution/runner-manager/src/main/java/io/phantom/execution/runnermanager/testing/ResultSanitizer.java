package io.phantom.execution.runnermanager.testing;

import java.util.regex.Pattern;

/**
 * Redacts potential secret patterns and bounds summary text before reporting results.
 * Does not claim arbitrary untrusted output is perfectly sanitized.
 */
public final class ResultSanitizer {

    private static final int MAX_SUMMARY_LENGTH = 512;
    private static final Pattern TOKEN_PATTERN = Pattern.compile("(gh[psou]_[A-Za-z0-9_]+|Bearer\\s+[A-Za-z0-9\\-._~+/]+=*)");
    private static final Pattern PEM_PATTERN = Pattern.compile("-----BEGIN [A-Z ]*PRIVATE KEY-----[\\s\\S]*?-----END [A-Z ]*PRIVATE KEY-----");

    private ResultSanitizer() {
    }

    public static String sanitizeSummary(String input) {
        if (input == null || input.isBlank()) {
            return "";
        }
        String redacted = PEM_PATTERN.matcher(input).replaceAll("[REDACTED]");
        redacted = TOKEN_PATTERN.matcher(redacted).replaceAll("[REDACTED]");
        redacted = redacted.replaceAll("[\\r\\n]+", " ").trim();
        if (redacted.length() > MAX_SUMMARY_LENGTH) {
            return redacted.substring(0, MAX_SUMMARY_LENGTH - 3) + "...";
        }
        return redacted;
    }
}
