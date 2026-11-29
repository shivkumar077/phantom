package io.phantom.connector.experiment;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Sanitizes untrusted experiment workload outputs and enforces strict size/content bounds.
 * Never permits secrets, private keys, bearer tokens, or raw environment dumps.
 */
public final class ExperimentResultSanitizer {

    public static final int MAX_CHECKS = 20;
    public static final int MAX_LINE_CHARS = 256;
    public static final int MAX_TOTAL_CHARS = 4096;

    private static final Pattern SECRET_PATTERN = Pattern.compile(
            "(?i)(password|passwd|secret|token|bearer|api[_-]?key|private[_-]?key|begin\\s+.*private\\s+key|aws_secret|ghp_|ghs_|eyJ[A-Za-z0-9_-]+\\.)");

    public List<String> sanitizeChecks(List<String> rawChecks) {
        if (rawChecks == null || rawChecks.isEmpty()) {
            return List.of();
        }
        List<String> sanitized = new ArrayList<>();
        int totalChars = 0;
        for (String line : rawChecks) {
            if (sanitized.size() >= MAX_CHECKS || totalChars >= MAX_TOTAL_CHARS) {
                break;
            }
            if (line == null || line.isBlank()) {
                continue;
            }
            String cleaned = line.replaceAll("[\\r\\n\\t]+", " ").trim();
            if (SECRET_PATTERN.matcher(cleaned).find()) {
                cleaned = "[REDACTED_SENSITIVE_OUTPUT]";
            }
            if (cleaned.length() > MAX_LINE_CHARS) {
                cleaned = cleaned.substring(0, MAX_LINE_CHARS);
            }
            if (totalChars + cleaned.length() > MAX_TOTAL_CHARS) {
                cleaned = cleaned.substring(0, Math.max(0, MAX_TOTAL_CHARS - totalChars));
            }
            if (!cleaned.isEmpty()) {
                sanitized.add(cleaned);
                totalChars += cleaned.length();
            }
        }
        return List.copyOf(sanitized);
    }
}
