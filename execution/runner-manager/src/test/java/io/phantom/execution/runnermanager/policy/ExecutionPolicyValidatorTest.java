package io.phantom.execution.runnermanager.policy;

import io.phantom.execution.runnermanager.model.ExecutionRequest;
import io.phantom.execution.runnermanager.model.RunnerExecutionProfile;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExecutionPolicyValidatorTest {

    private static final String VALID_IMAGE =
            "ghcr.io/shivkumar077/phantom-java-runner@sha256:" + "a".repeat(64);

    private final ExecutionPolicyValidator validator =
            new ExecutionPolicyValidator(RunnerManagerProperties.defaults());

    @Test
    void acceptsValidExecutionRequest() {
        assertThatCode(() -> validator.validate(validRequest(
                RunnerExecutionProfile.JAVA_UNIT_TEST, VALID_IMAGE, 1000, 1024, Duration.ofMinutes(5), "ISOLATED")))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsUnsupportedExecutionProfile() {
        RunnerManagerProperties restricted = new RunnerManagerProperties(
                "phantom-execution", 300, 4000, 8192, Duration.ofMinutes(30),
                "512Mi", "128Mi", null, null,
                Set.of(RunnerExecutionProfile.JAVA_UNIT_TEST),
                Set.of("ISOLATED"),
                Set.of()
        );
        ExecutionPolicyValidator restrictedValidator = new ExecutionPolicyValidator(restricted);

        assertThatThrownBy(() -> restrictedValidator.validate(validRequest(
                RunnerExecutionProfile.INFRASTRUCTURE_SIMULATION, VALID_IMAGE, 1000, 1024,
                Duration.ofMinutes(5), "ISOLATED")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported execution profile");
    }

    @Test
    void rejectsMutableRunnerImageTag() {
        assertThatThrownBy(() -> validator.validate(validRequest(
                RunnerExecutionProfile.JAVA_UNIT_TEST,
                "ghcr.io/shivkumar077/phantom-java-runner:latest",
                1000, 1024, Duration.ofMinutes(5), "ISOLATED")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("immutable digest-pinned");
    }

    @Test
    void rejectsExcessiveResourceLimits() {
        assertThatThrownBy(() -> validator.validate(validRequest(
                RunnerExecutionProfile.JAVA_UNIT_TEST, VALID_IMAGE, 16000, 1024,
                Duration.ofMinutes(5), "ISOLATED")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cpuLimitMillicores");
    }

    @Test
    void rejectsUnapprovedNetworkPolicyProfile() {
        assertThatThrownBy(() -> validator.validate(validRequest(
                RunnerExecutionProfile.JAVA_UNIT_TEST, VALID_IMAGE, 1000, 1024,
                Duration.ofMinutes(5), "UNRESTRICTED_INTERNET")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("networkPolicyProfile");
    }

    private ExecutionRequest validRequest(
            RunnerExecutionProfile profile,
            String image,
            int cpu,
            int memory,
            Duration timeout,
            String networkPolicy
    ) {
        return new ExecutionRequest(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                1,
                "a".repeat(40),
                profile,
                image,
                cpu,
                memory,
                timeout,
                networkPolicy,
                "corr-1"
        );
    }
}
