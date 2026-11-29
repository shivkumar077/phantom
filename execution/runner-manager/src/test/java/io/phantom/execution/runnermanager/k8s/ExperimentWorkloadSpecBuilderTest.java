package io.phantom.execution.runnermanager.k8s;

import io.fabric8.kubernetes.api.model.batch.v1.Job;
import io.phantom.execution.runnermanager.k8s.ExperimentWorkloadSpecBuilder.ExperimentWorkloadRequest;
import io.phantom.execution.runnermanager.model.RunnerExecutionProfile;
import io.phantom.execution.runnermanager.policy.RunnerManagerProperties;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExperimentWorkloadSpecBuilderTest {

    @Test
    void buildsHardenedDisposableJobSpecWithZeroK8sPermissionsAndDefaultDenyNetworkLabel() {
        RunnerManagerProperties props = new RunnerManagerProperties(
                "phantom-execution",
                300,
                1000,
                1024,
                Duration.ofSeconds(120),
                "256Mi",
                "64Mi",
                null,
                "ghcr.io/phantom/checkout@sha256:" + "1".repeat(64),
                Set.of(RunnerExecutionProfile.JAVA_UNIT_TEST),
                Set.of("default-deny"),
                Set.of("ghcr.io/phantom/exp-validator@sha256:" + "a".repeat(64))
        );
        ExperimentWorkloadSpecBuilder builder = new ExperimentWorkloadSpecBuilder(props);

        Job job = builder.build(new ExperimentWorkloadRequest(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                7L,
                "POD_FAILURE",
                "namespace:payments",
                "ghcr.io/phantom/exp-validator@sha256:" + "a".repeat(64),
                "default-deny",
                60,
                250,
                256
        ));

        var podSpec = job.getSpec().getTemplate().getSpec();
        assertThat(podSpec.getServiceAccountName()).isEqualTo("phantom-runner-untrusted");
        assertThat(podSpec.getAutomountServiceAccountToken()).isFalse();
        assertThat(podSpec.getHostNetwork()).isFalse();
        assertThat(podSpec.getHostPID()).isFalse();
        assertThat(podSpec.getHostIPC()).isFalse();
        assertThat(podSpec.getInitContainers()).isEmpty();
        assertThat(podSpec.getSecurityContext().getRunAsNonRoot()).isTrue();
        assertThat(podSpec.getSecurityContext().getRunAsUser()).isEqualTo(10001L);
        assertThat(podSpec.getSecurityContext().getSeccompProfile().getType()).isEqualTo("RuntimeDefault");

        var container = podSpec.getContainers().getFirst();
        assertThat(container.getSecurityContext().getAllowPrivilegeEscalation()).isFalse();
        assertThat(container.getSecurityContext().getReadOnlyRootFilesystem()).isTrue();
        assertThat(container.getSecurityContext().getCapabilities().getDrop()).containsExactly("ALL");
        assertThat(job.getMetadata().getLabels()).containsEntry("app.kubernetes.io/name", "phantom-runner");
        assertThat(job.getSpec().getActiveDeadlineSeconds()).isEqualTo(60L);

        assertThatThrownBy(() -> builder.build(new ExperimentWorkloadRequest(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                8L, "POD_FAILURE", "namespace:payments", "mutable:latest", "default-deny", 60, 250, 256)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("sha256");
    }
}
