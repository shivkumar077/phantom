package io.phantom.connector.experiment;

import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentContractPayload;

import java.time.Instant;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Enforces customer-local experiment policy with default-deny semantics and kill switches.
 * Never supports any bypass flag or production execution override.
 */
public final class LocalExperimentPolicyEngine {

    public record PolicyDecision(boolean allowed, String reason) {
    }

    private final AtomicReference<LocalExperimentPolicy> policyRef;
    private final ExperimentAuditLog auditLog;

    public LocalExperimentPolicyEngine(LocalExperimentPolicy initialPolicy, ExperimentAuditLog auditLog) {
        this.policyRef = new AtomicReference<>(
                Objects.requireNonNull(initialPolicy, "initialPolicy must not be null"));
        this.auditLog = Objects.requireNonNull(auditLog, "auditLog must not be null");
    }

    public LocalExperimentPolicy currentPolicy() {
        return policyRef.get();
    }

    public void updatePolicy(LocalExperimentPolicy updated, String reason, Instant now) {
        Objects.requireNonNull(updated, "updated policy must not be null");
        policyRef.set(updated);
        auditLog.record(
                null,
                null,
                null,
                ExperimentAuditLog.EventType.POLICY_UPDATED,
                updated.enabled() ? "ENABLED" : "DISABLED",
                "Local policy updated: " + (reason == null ? "unspecified" : reason),
                now
        );
    }

    public void activateGlobalKillSwitch(String reason, Instant now) {
        LocalExperimentPolicy current = policyRef.get();
        LocalExperimentPolicy killed = new LocalExperimentPolicy(
                current.enabled(),
                true,
                current.disabledEnvironments(),
                current.disabledExperiments(),
                current.allowedEnvironmentTypes(),
                current.allowedProfiles(),
                current.allowedTargetScopes(),
                current.experimentAllowlist(),
                current.scenarioAllowlist(),
                current.allowedNetworkProfiles(),
                current.maxDurationSeconds(),
                current.maxCpuMillicores(),
                current.maxMemoryMb(),
                current.maxConcurrentExecutions()
        );
        policyRef.set(killed);
        auditLog.record(
                null,
                null,
                null,
                ExperimentAuditLog.EventType.KILL_SWITCH_ACTIVATED,
                "GLOBAL_DISABLED",
                reason == null ? "Global kill switch activated" : reason,
                now
        );
    }

    public void disableEnvironment(UUID environmentId, String reason, Instant now) {
        LocalExperimentPolicy current = policyRef.get();
        Set<UUID> envs = new HashSet<>(current.disabledEnvironments());
        envs.add(environmentId);
        policyRef.set(new LocalExperimentPolicy(
                current.enabled(), current.globalKillSwitch(), Set.copyOf(envs),
                current.disabledExperiments(), current.allowedEnvironmentTypes(),
                current.allowedProfiles(), current.allowedTargetScopes(),
                current.experimentAllowlist(), current.scenarioAllowlist(),
                current.allowedNetworkProfiles(), current.maxDurationSeconds(),
                current.maxCpuMillicores(), current.maxMemoryMb(), current.maxConcurrentExecutions()
        ));
        auditLog.record(null, null, environmentId, ExperimentAuditLog.EventType.KILL_SWITCH_ACTIVATED,
                "ENV_DISABLED", reason == null ? "Environment disabled" : reason, now);
    }

    public void disableExperiment(UUID experimentId, String reason, Instant now) {
        LocalExperimentPolicy current = policyRef.get();
        Set<UUID> exps = new HashSet<>(current.disabledExperiments());
        exps.add(experimentId);
        policyRef.set(new LocalExperimentPolicy(
                current.enabled(), current.globalKillSwitch(), current.disabledEnvironments(),
                Set.copyOf(exps), current.allowedEnvironmentTypes(),
                current.allowedProfiles(), current.allowedTargetScopes(),
                current.experimentAllowlist(), current.scenarioAllowlist(),
                current.allowedNetworkProfiles(), current.maxDurationSeconds(),
                current.maxCpuMillicores(), current.maxMemoryMb(), current.maxConcurrentExecutions()
        ));
        auditLog.record(null, null, null, ExperimentAuditLog.EventType.KILL_SWITCH_ACTIVATED,
                "EXPERIMENT_DISABLED", "Experiment " + experimentId + ": " + reason, now);
    }

    public PolicyDecision evaluate(ExperimentContractPayload payload, int activeExecutions) {
        LocalExperimentPolicy policy = policyRef.get();
        if (!policy.enabled()) {
            return new PolicyDecision(false, "Customer-local experiment execution is disabled (default-deny)");
        }
        if (policy.globalKillSwitch()) {
            return new PolicyDecision(false, "Customer-local global kill switch is active");
        }
        if (policy.disabledEnvironments().contains(payload.environmentId())) {
            return new PolicyDecision(false, "Environment is disabled by customer-local kill switch");
        }
        if (policy.disabledExperiments().contains(payload.experimentId())) {
            return new PolicyDecision(false, "Experiment is disabled by customer-local kill switch");
        }
        if (payload.environmentType() == null
                || "PRODUCTION".equalsIgnoreCase(payload.environmentType())
                || !policy.allowedEnvironmentTypes().contains(payload.environmentType().toUpperCase())) {
            return new PolicyDecision(false, "Environment type is not permitted: " + payload.environmentType());
        }
        if (!policy.allowedProfiles().contains(payload.executionProfile())) {
            return new PolicyDecision(false, "Execution profile not permitted: " + payload.executionProfile());
        }
        if (!policy.allowedTargetScopes().isEmpty()
                && !policy.allowedTargetScopes().contains(payload.targetScope())) {
            return new PolicyDecision(false, "Target scope not in customer allowlist: " + payload.targetScope());
        }
        if (!policy.experimentAllowlist().isEmpty()
                && !policy.experimentAllowlist().contains(payload.experimentId())) {
            return new PolicyDecision(false, "Experiment ID not in customer allowlist");
        }
        if (!policy.scenarioAllowlist().isEmpty()
                && !policy.scenarioAllowlist().contains(payload.scenarioType())) {
            return new PolicyDecision(false, "Scenario type not in customer allowlist: " + payload.scenarioType());
        }
        if (!policy.allowedNetworkProfiles().contains(payload.networkPolicyProfile())) {
            return new PolicyDecision(false, "Network policy profile not allowed: " + payload.networkPolicyProfile());
        }
        if (payload.resourceLimits().maxDurationSeconds() > policy.maxDurationSeconds()
                || payload.resourceLimits().maxCpuMillicores() > policy.maxCpuMillicores()
                || payload.resourceLimits().maxMemoryMb() > policy.maxMemoryMb()) {
            return new PolicyDecision(false, "Contract resource limits exceed customer-local policy caps");
        }
        if (activeExecutions >= policy.maxConcurrentExecutions()) {
            return new PolicyDecision(false, "Customer-local concurrency limit reached");
        }
        return new PolicyDecision(true, "ALLOW");
    }
}
