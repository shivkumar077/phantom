package io.phantom.execution.runnermanager.testing;

import io.phantom.execution.runnermanager.lifecycle.RunnerState;
import io.phantom.execution.runnermanager.model.RunnerExecutionProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MavenSurefireResultParserTest {

    @TempDir
    Path tempDir;

    private final MavenSurefireResultParser parser = new MavenSurefireResultParser();
    private final UUID jobId = UUID.randomUUID();
    private final String sha = "a".repeat(40);

    @Test
    void parsesSuccessfulSurefireReport() throws Exception {
        Files.writeString(tempDir.resolve("TEST-AppTest.xml"),
                "<testsuite name=\"AppTest\" tests=\"5\" failures=\"0\" errors=\"0\" skipped=\"1\"/>");

        MavenTestExecutionResult result = parser.parse(
                jobId, sha, RunnerExecutionProfile.JAVA_UNIT_TEST, tempDir, 0, false, 1200L);

        assertThat(result.status()).isEqualTo(RunnerState.COMPLETED);
        assertThat(result.totalTests()).isEqualTo(5);
        assertThat(result.passedTests()).isEqualTo(4);
        assertThat(result.failedTests()).isZero();
        assertThat(result.skippedTests()).isEqualTo(1);
    }

    @Test
    void parsesFailedTestsAndRejectsMissingOrMalformedReports() throws Exception {
        // Missing reports even with exitCode 0 -> FAILED (never falsely COMPLETED)
        MavenTestExecutionResult missing = parser.parse(
                jobId, sha, RunnerExecutionProfile.JAVA_UNIT_TEST, tempDir, 0, false, 100L);
        assertThat(missing.status()).isEqualTo(RunnerState.FAILED);
        assertThat(missing.failureCategory()).isEqualTo("MISSING_TEST_REPORTS");

        // Compilation/build failure before tests start (exitCode != 0 and no reports)
        MavenTestExecutionResult compileErr = parser.parse(
                jobId, sha, RunnerExecutionProfile.JAVA_UNIT_TEST, tempDir, 1, false, 100L);
        assertThat(compileErr.status()).isEqualTo(RunnerState.FAILED);
        assertThat(compileErr.failureCategory()).isEqualTo("BUILD_OR_COMPILATION_FAILURE");

        // Test failure
        Path failDir = Files.createDirectory(tempDir.resolve("fail"));
        Files.writeString(failDir.resolve("TEST-FailTest.xml"),
                "<testsuite name=\"FailTest\" tests=\"3\" failures=\"1\" errors=\"1\" skipped=\"0\"/>");
        MavenTestExecutionResult failed = parser.parse(
                jobId, sha, RunnerExecutionProfile.JAVA_UNIT_TEST, failDir, 1, false, 500L);
        assertThat(failed.status()).isEqualTo(RunnerState.FAILED);
        assertThat(failed.failedTests()).isEqualTo(2);
        assertThat(failed.failureCategory()).isEqualTo("TEST_FAILURES");

        // Malformed XML
        Path badDir = Files.createDirectory(tempDir.resolve("bad"));
        Files.writeString(badDir.resolve("TEST-Bad.xml"), "<testsuite><broken");
        MavenTestExecutionResult malformed = parser.parse(
                jobId, sha, RunnerExecutionProfile.JAVA_UNIT_TEST, badDir, 0, false, 100L);
        assertThat(malformed.status()).isEqualTo(RunnerState.FAILED);
        assertThat(malformed.failureCategory()).isEqualTo("MALFORMED_TEST_REPORT");

        // Timeout
        MavenTestExecutionResult timedOut = parser.parse(
                jobId, sha, RunnerExecutionProfile.JAVA_UNIT_TEST, tempDir, 137, true, 300_000L);
        assertThat(timedOut.status()).isEqualTo(RunnerState.TIMED_OUT);

        // Unsupported profile rejected
        assertThatThrownBy(() -> parser.parse(
                jobId, sha, RunnerExecutionProfile.JAVA_INTEGRATION_TEST, tempDir, 0, false, 100L))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
