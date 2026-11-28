package io.phantom.connector.manifest;

import java.util.Set;

/**
 * Local conservative policy bounds enforced by the customer-side connector.
 */
public record ExecutionPolicy(
        Set<ExecutionProfile> allowedProfiles,
        int maxCpuMillicores,
        int maxMemoryMb,
        int maxDurationSeconds,
        Set<String> allowedNetworkPolicyProfiles,
        Set<String> approvedRunnerImageDigests
) {
    public static ExecutionPolicy conservativeDefaults() {
        return new ExecutionPolicy(
                Set.of(ExecutionProfile.values()),
                4000,
                8192,
                1800,
                Set.of("ISOLATED", "RESTRICTED_EGRESS"),
                Set.of()
        );
    }
}
