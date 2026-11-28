package io.phantom.execution.runnermanager.k8s;

import io.fabric8.kubernetes.api.model.CapabilitiesBuilder;
import io.fabric8.kubernetes.api.model.ContainerBuilder;
import io.fabric8.kubernetes.api.model.EmptyDirVolumeSourceBuilder;
import io.fabric8.kubernetes.api.model.EnvVarBuilder;
import io.fabric8.kubernetes.api.model.PodSecurityContextBuilder;
import io.fabric8.kubernetes.api.model.Quantity;
import io.fabric8.kubernetes.api.model.ResourceRequirementsBuilder;
import io.fabric8.kubernetes.api.model.SeccompProfileBuilder;
import io.fabric8.kubernetes.api.model.SecurityContextBuilder;
import io.fabric8.kubernetes.api.model.VolumeBuilder;
import io.fabric8.kubernetes.api.model.VolumeMountBuilder;
import io.fabric8.kubernetes.api.model.batch.v1.Job;
import io.fabric8.kubernetes.api.model.batch.v1.JobBuilder;
import io.phantom.execution.runnermanager.model.ExecutionRequest;
import io.phantom.execution.runnermanager.policy.RunnerManagerProperties;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Generates hardened, disposable Kubernetes Job specifications for untrusted execution.
 * Uses a trusted initContainer (workspace-init) to populate a per-job emptyDir /workspace,
 * which is then mounted readOnly=true in the untrusted runner container.
 */
public final class KubernetesJobSpecBuilder {

    public static final long FIXED_NON_ROOT_UID = 10001L;
    public static final long FIXED_NON_ROOT_GID = 10001L;

    private final RunnerManagerProperties properties;

    public KubernetesJobSpecBuilder(RunnerManagerProperties properties) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    public static String jobNameFor(UUID jobId, int attemptNumber) {
        return "phantom-job-" + jobId.toString().replace("-", "").substring(0, 12)
                + "-a" + attemptNumber;
    }

    public Job build(ExecutionRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        String jobName = jobNameFor(request.jobId(), request.attemptNumber());

        Map<String, String> labels = Map.of(
                "app.kubernetes.io/name", "phantom-runner",
                "app.kubernetes.io/managed-by", "phantom-runner-manager",
                "phantom.io/job-id", request.jobId().toString(),
                "phantom.io/attempt", String.valueOf(request.attemptNumber()),
                "phantom.io/profile", request.executionProfile().name(),
                "phantom.io/network-policy", request.networkPolicyProfile()
        );

        Map<String, String> annotations = Map.of(
                "phantom.io/correlation-id", request.correlationId(),
                "phantom.io/commit-sha", request.commitSha()
        );

        var containerSecurity = new SecurityContextBuilder()
                .withPrivileged(false)
                .withAllowPrivilegeEscalation(false)
                .withReadOnlyRootFilesystem(true)
                .withRunAsNonRoot(true)
                .withRunAsUser(FIXED_NON_ROOT_UID)
                .withRunAsGroup(FIXED_NON_ROOT_GID)
                .withCapabilities(new CapabilitiesBuilder()
                        .addToDrop("ALL")
                        .build())
                .build();

        var workspaceInitContainer = new ContainerBuilder()
                .withName("workspace-init")
                .withImage(properties.trustedCheckoutImageDigest())
                .withImagePullPolicy("IfNotPresent")
                .withSecurityContext(containerSecurity)
                .withEnv(
                        new EnvVarBuilder().withName("PHANTOM_JOB_ID").withValue(request.jobId().toString()).build(),
                        new EnvVarBuilder().withName("PHANTOM_TENANT_ID").withValue(request.tenantId().toString()).build(),
                        new EnvVarBuilder().withName("PHANTOM_ATTEMPT_NUMBER").withValue(String.valueOf(request.attemptNumber())).build(),
                        new EnvVarBuilder().withName("PHANTOM_COMMIT_SHA").withValue(request.commitSha()).build()
                )
                .withVolumeMounts(
                        new VolumeMountBuilder()
                                .withName("workspace")
                                .withMountPath("/workspace")
                                .withReadOnly(false)
                                .build(),
                        new VolumeMountBuilder()
                                .withName("init-tmp")
                                .withMountPath("/tmp")
                                .build()
                )
                .build();

        var runnerContainer = new ContainerBuilder()
                .withName("runner")
                .withImage(request.runnerImageDigest())
                .withImagePullPolicy("IfNotPresent")
                .withSecurityContext(containerSecurity)
                .withResources(new ResourceRequirementsBuilder()
                        .addToRequests("cpu", new Quantity(request.cpuLimitMillicores() + "m"))
                        .addToRequests("memory", new Quantity(request.memoryLimitMb() + "Mi"))
                        .addToLimits("cpu", new Quantity(request.cpuLimitMillicores() + "m"))
                        .addToLimits("memory", new Quantity(request.memoryLimitMb() + "Mi"))
                        .build())
                .withVolumeMounts(
                        new VolumeMountBuilder()
                                .withName("workspace")
                                .withMountPath("/workspace")
                                .withReadOnly(true)
                                .build(),
                        new VolumeMountBuilder()
                                .withName("tmp")
                                .withMountPath("/tmp")
                                .build()
                )
                .build();

        var podSpecBuilder = new io.fabric8.kubernetes.api.model.PodSpecBuilder()
                .withRestartPolicy("Never")
                .withServiceAccountName("phantom-runner-untrusted")
                .withAutomountServiceAccountToken(false)
                .withHostNetwork(false)
                .withHostPID(false)
                .withHostIPC(false)
                .withSecurityContext(new PodSecurityContextBuilder()
                        .withRunAsNonRoot(true)
                        .withRunAsUser(FIXED_NON_ROOT_UID)
                        .withRunAsGroup(FIXED_NON_ROOT_GID)
                        .withFsGroup(FIXED_NON_ROOT_GID)
                        .withSeccompProfile(new SeccompProfileBuilder()
                                .withType("RuntimeDefault")
                                .build())
                        .build())
                .withInitContainers(workspaceInitContainer)
                .withContainers(runnerContainer)
                .withVolumes(
                        new VolumeBuilder()
                                .withName("workspace")
                                .withEmptyDir(new EmptyDirVolumeSourceBuilder()
                                        .withSizeLimit(new Quantity(properties.workspaceSizeLimit()))
                                        .build())
                                .build(),
                        new VolumeBuilder()
                                .withName("tmp")
                                .withEmptyDir(new EmptyDirVolumeSourceBuilder()
                                        .withSizeLimit(new Quantity(properties.tmpSizeLimit()))
                                        .build())
                                .build(),
                        new VolumeBuilder()
                                .withName("init-tmp")
                                .withEmptyDir(new EmptyDirVolumeSourceBuilder()
                                        .withSizeLimit(new Quantity("64Mi"))
                                        .build())
                                .build()
                );

        if (properties.runtimeClassName() != null && !properties.runtimeClassName().isBlank()) {
            podSpecBuilder.withRuntimeClassName(properties.runtimeClassName());
        }

        return new JobBuilder()
                .withNewMetadata()
                    .withName(jobName)
                    .withNamespace(properties.executionNamespace())
                    .withLabels(labels)
                    .withAnnotations(annotations)
                .endMetadata()
                .withNewSpec()
                    .withBackoffLimit(0)
                    .withActiveDeadlineSeconds(request.executionTimeout().toSeconds())
                    .withTtlSecondsAfterFinished(properties.ttlSecondsAfterFinished())
                    .withNewTemplate()
                        .withNewMetadata()
                            .withLabels(labels)
                            .withAnnotations(annotations)
                        .endMetadata()
                        .withSpec(podSpecBuilder.build())
                    .endTemplate()
                .endSpec()
                .build();
    }
}
