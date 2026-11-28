package io.phantom.execution.runnermanager.testing;

import io.phantom.execution.runnermanager.lifecycle.RunnerState;
import io.phantom.execution.runnermanager.model.RunnerExecutionProfile;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * Parses Maven Surefire XML reports safely (XXE disabled) and produces a bounded
 * {@link MavenTestExecutionResult}. Never treats missing reports as a successful run.
 */
public final class MavenSurefireResultParser {

    public MavenTestExecutionResult parse(
            UUID jobId,
            String commitSha,
            RunnerExecutionProfile profile,
            Path surefireReportsDir,
            int exitCode,
            boolean timedOut,
            long durationMs
    ) {
        JavaUnitTestProfileGuard.assertSupported(profile);

        if (timedOut) {
            return new MavenTestExecutionResult(
                    jobId, commitSha, profile, RunnerState.TIMED_OUT,
                    0, 0, 0, 0, durationMs, exitCode,
                    "EXECUTION_TIMEOUT", "Execution exceeded configured timeout");
        }

        List<Path> reportFiles = findReportFiles(surefireReportsDir);
        if (reportFiles.isEmpty()) {
            String category = exitCode != 0 ? "BUILD_OR_COMPILATION_FAILURE" : "MISSING_TEST_REPORTS";
            String summary = exitCode != 0
                    ? "Maven build failed before Surefire test reports were produced"
                    : "No Surefire test reports found; cannot verify test success";
            return new MavenTestExecutionResult(
                    jobId, commitSha, profile, RunnerState.FAILED,
                    0, 0, 0, 0, durationMs, exitCode, category, summary);
        }

        int total = 0;
        int failures = 0;
        int errors = 0;
        int skipped = 0;

        DocumentBuilder builder = createSafeDocumentBuilder();
        for (Path report : reportFiles) {
            try {
                Document doc = builder.parse(report.toFile());
                Element root = doc.getDocumentElement();
                if (!"testsuite".equals(root.getTagName())) {
                    return malformedResult(jobId, commitSha, profile, durationMs, exitCode,
                            "Unexpected XML root element: " + root.getTagName());
                }
                total += parseNonNegativeInt(root.getAttribute("tests"));
                failures += parseNonNegativeInt(root.getAttribute("failures"));
                errors += parseNonNegativeInt(root.getAttribute("errors"));
                skipped += parseNonNegativeInt(root.getAttribute("skipped"));
            } catch (SAXException | IOException | IllegalArgumentException ex) {
                return malformedResult(jobId, commitSha, profile, durationMs, exitCode,
                        ResultSanitizer.sanitizeSummary("Malformed Surefire XML: " + ex.getMessage()));
            }
        }

        int failedTotal = failures + errors;
        int passed = Math.max(0, total - failedTotal - skipped);
        boolean success = exitCode == 0 && failedTotal == 0 && total > 0;
        RunnerState finalState = success ? RunnerState.COMPLETED : RunnerState.FAILED;
        String failureCategory = success ? null : (failedTotal > 0 ? "TEST_FAILURES" : "BUILD_FAILURE");
        String summary = String.format(
                "total=%d, passed=%d, failed=%d, skipped=%d", total, passed, failedTotal, skipped);

        return new MavenTestExecutionResult(
                jobId, commitSha, profile, finalState,
                total, passed, failedTotal, skipped, durationMs, exitCode, failureCategory, summary);
    }

    private List<Path> findReportFiles(Path dir) {
        if (dir == null || !Files.isDirectory(dir)) {
            return List.of();
        }
        try (var stream = Files.list(dir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> {
                        String name = p.getFileName().toString();
                        return name.startsWith("TEST-") && name.endsWith(".xml");
                    })
                    .toList();
        } catch (IOException ex) {
            return List.of();
        }
    }

    private MavenTestExecutionResult malformedResult(
            UUID jobId, String commitSha, RunnerExecutionProfile profile,
            long durationMs, int exitCode, String message
    ) {
        return new MavenTestExecutionResult(
                jobId, commitSha, profile, RunnerState.FAILED,
                0, 0, 0, 0, durationMs, exitCode, "MALFORMED_TEST_REPORT", message);
    }

    private int parseNonNegativeInt(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        int parsed = Integer.parseInt(value.trim());
        if (parsed < 0) {
            throw new IllegalArgumentException("Negative count in Surefire report");
        }
        return parsed;
    }

    private DocumentBuilder createSafeDocumentBuilder() {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            return factory.newDocumentBuilder();
        } catch (ParserConfigurationException ex) {
            throw new IllegalStateException("Failed to configure safe XML parser", ex);
        }
    }
}
