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
import io.phantom.execution.runnermanager.policy.RunnerManagerProperties;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Generates hardened, disposable Kubernetes Job specifications for controlled experiment
 * SANDBOX_VALIDATION workloads. Never mounts Kubernetes API tokens, host paths, or connector keys.
 */
public final class ExperimentWorkloadSpecBuilder {

    public static final long FIXED_NON_ROOT_UID = KubernetesJobSpecBuilder.FIXED_NON_ROOT_UID;
    public static final long FIXED_NON_ROOT_GID = KubernetesJobSpecBuilder.FIXED_NON_ROOT_GID;
    private static final Pattern IMAGE_DIGEST_PATTERN = Pattern.compile("^.+@sha256:[0-9a-f]{64}$|^sha256:[0-9a-f]{64}$");

    private final RunnerManagerProperties properties;

    public ExperimentWorkloadSpecBuilder(RunnerManagerProperties properties) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    public record ExperimentWorkloadRequest(
            UUID executionId,
            UUID contractId,
            UUID tenantId,
            UUID environmentId,
            UUID experimentId,
            long fencingToken,
            String scenarioType,
            String targetScope,
            String runnerImageDigest,
            String networkPolicyProfile,
            int maxDurationSeconds,
            int maxCpuMillicores,
            int maxMemoryMb
    ) {
    }

    public static String jobNameFor(UUID executionId, long fencingToken) {
        return "phantom-exp-" + executionId.toString().replace("-", "").substring(0, 12)
                + "-f" + fencingToken;
    }

    public Job build(ExperimentWorkloadRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        if (request.runnerImageDigest() == null
                || !IMAGE_DIGEST_PATTERN.matcher(request.runnerImageDigest().trim()).matches()) {
            throw new IllegalArgumentException("runnerImageDigest must be an immutable sha256 digest");
        }
        if (request.maxDurationSeconds() <= 0 || request.maxCpuMillicores() <= 0 || request.maxMemoryMb() <= 0) {
            throw new IllegalArgumentException("Resource and duration limits must be positive");
        }

        String jobName = jobNameFor(request.executionId(), request.fencingToken());
        Map<String, String> labels = Map.of(
                "app.kubernetes.io/name", "phantom-runner",
                "app.kubernetes.io/managed-by", "phantom-runner-manager",
                "phantom.io/execution-id", request.executionId().toString(),
                "phantom.io/experiment-id", request.experimentId().toString(),
                "phantom.io/network-policy", request.networkPolicyProfile()
        );

        var containerSecurity = new SecurityContextBuilder()
                .withPrivileged(false)
                .withAllowPrivilegeEscalation(false)
                .withReadOnlyRootFilesystem(true)
                .withRunAsNonRoot(true)
                .withRunAsUser(FIXED_NON_ROOT_UID)
                .withRunAsGroup(FIXED_NON_ROOT_GID)
                .withCapabilities(new CapabilitiesBuilder().addToDrop("ALL").build())
                .build();

        var container = new ContainerBuilder()
                .withName("experiment-sandbox-validator")
                .withImage(request.runnerImageDigest().trim())
                .withImagePullPolicy("IfNotPresent")
                .withSecurityContext(containerSecurity)
                .withEnv(
                        new EnvVarBuilder().withName("PHANTOM_EXECUTION_ID").withValue(request.executionId().toString()).build(),
                        new EnvVarBuilder().withName("PHANTOM_SCENARIO_TYPE").withValue(request.scenarioType()).build(),
                        new EnvVarBuilder().withName("PHANTOM_TARGET_SCOPE").withValue(request.targetScope()).build()
                )
                .withResources(new ResourceRequirementsBuilder()
                        .addToRequests("cpu", new Quantity(request.maxCpuMillicores() + "m"))
                        .addToRequests("memory", new Quantity(request.maxMemoryMb() + "Mi"))
                        .addToLimits("cpu", new Quantity(request.maxCpuMillicores() + "m"))
                        .addToLimits("memory", new Quantity(request.maxMemoryMb() + "Mi"))
                        .build())
                .withVolumeMounts(new VolumeMountBuilder()
                        .withName("tmp")
                        .withMountPath("/tmp")
                        .build())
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
                        .withSeccompProfile(new SeccompProfileBuilder().withType("RuntimeDefault").build())
                        .build())
                .withContainers(container)
                .withVolumes(new VolumeBuilder()
                        .withName("tmp")
                        .withEmptyDir(new EmptyDirVolumeSourceBuilder()
                                .withSizeLimit(new Quantity("64Mi"))
                                .build())
                        .build());

        if (properties.runtimeClassName() != null && !properties.runtimeClassName().isBlank()) {
            podSpecBuilder.withRuntimeClassName(properties.runtimeClassName());
        }

        return new JobBuilder()
                .withNewMetadata()
                    .withName(jobName)
                    .withNamespace(properties.executionNamespace())
                    .withLabels(labels)
                .endMetadata()
                .withNewSpec()
                    .withBackoffLimit(0)
                    .withActiveDeadlineSeconds((long) request.maxDurationSeconds())
                    .withTtlSecondsAfterFinished(properties.ttlSecondsAfterFinished())
                    .withNewTemplate()
                        .withNewMetadata()
                            .withLabels(labels)
                        .endMetadata()
                        .withSpec(podSpecBuilder.build())
                    .endTemplate()
                .endSpec()
                .build();
    }
}
