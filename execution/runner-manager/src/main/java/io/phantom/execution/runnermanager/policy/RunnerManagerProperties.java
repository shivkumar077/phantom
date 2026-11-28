package io.phantom.execution.runnermanager.policy;

import io.phantom.execution.runnermanager.model.RunnerExecutionProfile;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.Set;

/**
 * Local trusted configuration for isolated Kubernetes Job provisioning.
 */
@ConfigurationProperties(prefix = "phantom.runner-manager")
public record RunnerManagerProperties(
        String executionNamespace,
        int ttlSecondsAfterFinished,
        int maxCpuMillicores,
        int maxMemoryMb,
        Duration maxExecutionTimeout,
        String workspaceSizeLimit,
        String tmpSizeLimit,
        String runtimeClassName,
        String trustedCheckoutImageDigest,
        Set<RunnerExecutionProfile> allowedProfiles,
        Set<String> allowedNetworkPolicyProfiles,
        Set<String> trustedRunnerImages
) {
    public RunnerManagerProperties {
        if (executionNamespace == null || executionNamespace.isBlank()) {
            executionNamespace = "phantom-execution";
        }
        if (ttlSecondsAfterFinished <= 0) {
            ttlSecondsAfterFinished = 300;
        }
        if (maxCpuMillicores <= 0) {
            maxCpuMillicores = 4000;
        }
        if (maxMemoryMb <= 0) {
            maxMemoryMb = 8192;
        }
        if (maxExecutionTimeout == null || maxExecutionTimeout.isZero() || maxExecutionTimeout.isNegative()) {
            maxExecutionTimeout = Duration.ofMinutes(30);
        }
        if (workspaceSizeLimit == null || workspaceSizeLimit.isBlank()) {
            workspaceSizeLimit = "512Mi";
        }
        if (tmpSizeLimit == null || tmpSizeLimit.isBlank()) {
            tmpSizeLimit = "128Mi";
        }
        if (trustedCheckoutImageDigest == null || trustedCheckoutImageDigest.isBlank()) {
            trustedCheckoutImageDigest = "ghcr.io/shivkumar077/phantom-checkout-helper@sha256:" + "0".repeat(64);
        }
        if (allowedProfiles == null || allowedProfiles.isEmpty()) {
            allowedProfiles = Set.of(RunnerExecutionProfile.values());
        }
        if (allowedNetworkPolicyProfiles == null || allowedNetworkPolicyProfiles.isEmpty()) {
            allowedNetworkPolicyProfiles = Set.of("ISOLATED", "RESTRICTED_EGRESS");
        }
        if (trustedRunnerImages == null) {
            trustedRunnerImages = Set.of();
        }
    }

    public static RunnerManagerProperties defaults() {
        return new RunnerManagerProperties(
                "phantom-execution",
                300,
                4000,
                8192,
                Duration.ofMinutes(30),
                "512Mi",
                "128Mi",
                null,
                "ghcr.io/shivkumar077/phantom-checkout-helper@sha256:" + "0".repeat(64),
                Set.of(RunnerExecutionProfile.values()),
                Set.of("ISOLATED", "RESTRICTED_EGRESS"),
                Set.of()
        );
    }
}
