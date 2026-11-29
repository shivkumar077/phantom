package io.phantom.connector.experiment;

import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentExecutionProfile;

import java.util.Set;
import java.util.UUID;

/**
 * Customer-local execution policy. Defaults to DENY (enabled = false, empty allowlists).
 * Production environments are always rejected with no bypass flag.
 */
public record LocalExperimentPolicy(
        boolean enabled,
        boolean globalKillSwitch,
        Set<UUID> disabledEnvironments,
        Set<UUID> disabledExperiments,
        Set<String> allowedEnvironmentTypes,
        Set<ExperimentExecutionProfile> allowedProfiles,
        Set<String> allowedTargetScopes,
        Set<UUID> experimentAllowlist,
        Set<String> scenarioAllowlist,
        Set<String> allowedNetworkProfiles,
        int maxDurationSeconds,
        int maxCpuMillicores,
        int maxMemoryMb,
        int maxConcurrentExecutions
) {
    public static LocalExperimentPolicy defaultDeny() {
        return new LocalExperimentPolicy(
                false,
                false,
                Set.of(),
                Set.of(),
                Set.of("STAGING", "DEV", "SANDBOX"),
                Set.of(ExperimentExecutionProfile.DRY_RUN),
                Set.of(),
                Set.of(),
                Set.of(),
                Set.of("default-deny"),
                60,
                500,
                512,
                1
        );
    }
}
