package io.phantom.execution.runnermanager.k8s;

import io.fabric8.kubernetes.api.model.Container;
import io.fabric8.kubernetes.api.model.PodSpec;
import io.fabric8.kubernetes.api.model.Volume;
import io.fabric8.kubernetes.api.model.batch.v1.Job;
import io.phantom.execution.runnermanager.model.ExecutionRequest;
import io.phantom.execution.runnermanager.model.RunnerExecutionProfile;
import io.phantom.execution.runnermanager.policy.RunnerManagerProperties;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class KubernetesJobSpecBuilderTest {

    private final KubernetesJobSpecBuilder builder =
            new KubernetesJobSpecBuilder(RunnerManagerProperties.defaults());

    @Test
    void buildsHardenedDisposableJobWithStrictPodSecurity() {
        UUID jobId = UUID.randomUUID();
        String digestImage = "ghcr.io/shivkumar077/phantom-java-runner@sha256:" + "a".repeat(64);
        ExecutionRequest request = new ExecutionRequest(
                jobId,
                UUID.randomUUID(),
                UUID.randomUUID(),
                RunnerExecutionProfile.JAVA_UNIT_TEST,
                digestImage,
                1000,
                1024,
                Duration.ofMinutes(10),
                "ISOLATED",
                "corr-test-1"
        );

        Job job = builder.build(request);

        assertThat(job.getMetadata().getNamespace()).isEqualTo("phantom-execution");
        assertThat(job.getMetadata().getLabels()).containsEntry("phantom.io/network-policy", "ISOLATED");
        assertThat(job.getSpec().getBackoffLimit()).isZero();
        assertThat(job.getSpec().getActiveDeadlineSeconds()).isEqualTo(600L);
        assertThat(job.getSpec().getTtlSecondsAfterFinished()).isEqualTo(300);

        PodSpec podSpec = job.getSpec().getTemplate().getSpec();
        assertThat(podSpec.getRestartPolicy()).isEqualTo("Never");
        assertThat(podSpec.getServiceAccountName()).isEqualTo("phantom-runner-untrusted");
        assertThat(podSpec.getAutomountServiceAccountToken()).isFalse();
        assertThat(podSpec.getHostNetwork()).isFalse();
        assertThat(podSpec.getHostPID()).isFalse();
        assertThat(podSpec.getHostIPC()).isFalse();
        assertThat(podSpec.getSecurityContext().getRunAsNonRoot()).isTrue();
        assertThat(podSpec.getSecurityContext().getRunAsUser()).isEqualTo(10001L);
        assertThat(podSpec.getSecurityContext().getSeccompProfile().getType()).isEqualTo("RuntimeDefault");

        Container container = podSpec.getContainers().getFirst();
        assertThat(container.getImage()).isEqualTo(digestImage);
        assertThat(container.getSecurityContext().getPrivileged()).isFalse();
        assertThat(container.getSecurityContext().getAllowPrivilegeEscalation()).isFalse();
        assertThat(container.getSecurityContext().getReadOnlyRootFilesystem()).isTrue();
        assertThat(container.getSecurityContext().getCapabilities().getDrop()).containsExactly("ALL");

        assertThat(podSpec.getVolumes())
                .extracting(Volume::getHostPath)
                .containsOnlyNulls();
        assertThat(podSpec.getVolumes())
                .extracting(Volume::getEmptyDir)
                .doesNotContainNull();
    }
}
