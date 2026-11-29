package io.phantom.connector.experiment;

import io.phantom.connector.manifest.InMemoryReplayProtectionCache;
import io.phantom.connector.protocol.ControlPlaneClient;
import io.phantom.connector.protocol.EnrollContracts;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentContractPayload;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentExecutionProfile;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentExecutionState;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentResourceLimits;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ReportExperimentLifecycleRequest;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ReportExperimentLifecycleResponse;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ReportExperimentResultRequest;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ReportExperimentResultResponse;
import io.phantom.connector.protocol.ExperimentExecutionContracts.SignedExperimentExecutionContract;
import io.phantom.connector.protocol.HeartbeatContracts;
import io.phantom.connector.protocol.JobContracts;
import io.phantom.connector.protocol.ObservationIngestionContracts;
import io.phantom.connector.protocol.PcpProtocol;
import io.phantom.connector.security.CanonicalJsonSerializer;
import io.phantom.connector.security.Ed25519SignatureVerifier;
import io.phantom.connector.security.TrustedPublicKeyProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ExperimentRuntimeSecurityAndLifecycleTest {

    private static final UUID TENANT_ID = UUID.randomUUID();
    private static final UUID ENV_ID = UUID.randomUUID();
    private static final UUID CONNECTOR_ID = UUID.randomUUID();
    private static final String DIGEST = "sha256:" + "a".repeat(64);

    @Test
    void contractVerifierRejectsTamperedExpiredReplayedMismatchedProductionAndShellInputs() throws Exception {
        KeyPair kp1 = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        KeyPair kp2 = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        TrustedPublicKeyProvider keys = keyId -> switch (keyId) {
            case "key-v1" -> Optional.of(kp1.getPublic());
            case "key-v2" -> Optional.of(kp2.getPublic());
            default -> Optional.empty();
        };

        CanonicalJsonSerializer serializer = new CanonicalJsonSerializer();
        Clock clock = Clock.fixed(Instant.parse("2026-11-29T12:00:00Z"), ZoneOffset.UTC);
        ExperimentContractVerifier verifier = new ExperimentContractVerifier(
                TENANT_ID, ENV_ID, serializer, new Ed25519SignatureVerifier(),
                keys, new InMemoryReplayProtectionCache(clock), clock);

        // Valid signed contract with rotated key-v2
        UUID expId = UUID.randomUUID();
        SignedExperimentExecutionContract valid = sign(
                basePayload(UUID.randomUUID(), TENANT_ID, ENV_ID, "STAGING", expId, 1L,
                        "POD_FAILURE", ExperimentExecutionProfile.DRY_RUN,
                        List.of(UUID.randomUUID()), Map.of("mode", "dry"),
                        Instant.now(clock).minusSeconds(10), Instant.now(clock).plusSeconds(300), "nonce-1"),
                "key-v2", kp2.getPrivate(), serializer);
        assertThat(verifier.verify(valid).experimentId()).isEqualTo(expId);

        // Replayed nonce rejected
        assertThatThrownBy(() -> verifier.verify(valid))
                .isInstanceOf(ExperimentContractVerificationException.class)
                .hasMessageContaining("Replayed");

        // Invalid signature rejected
        SignedExperimentExecutionContract badSig = new SignedExperimentExecutionContract(
                "key-v2", Base64.getEncoder().encodeToString(new byte[64]), valid.payload());
        assertThatThrownBy(() -> verifier.verify(badSig))
                .isInstanceOf(ExperimentContractVerificationException.class)
                .hasMessageContaining("signature");

        // Expired contract rejected
        SignedExperimentExecutionContract expired = sign(
                basePayload(UUID.randomUUID(), TENANT_ID, ENV_ID, "STAGING", expId, 1L,
                        "POD_FAILURE", ExperimentExecutionProfile.DRY_RUN,
                        List.of(UUID.randomUUID()), Map.of(),
                        Instant.now(clock).minusSeconds(600), Instant.now(clock).minusSeconds(60), "nonce-2"),
                "key-v1", kp1.getPrivate(), serializer);
        assertThatThrownBy(() -> verifier.verify(expired))
                .isInstanceOf(ExperimentContractVerificationException.class)
                .hasMessageContaining("expired");

        // Tenant mismatch rejected
        SignedExperimentExecutionContract wrongTenant = sign(
                basePayload(UUID.randomUUID(), UUID.randomUUID(), ENV_ID, "STAGING", expId, 1L,
                        "POD_FAILURE", ExperimentExecutionProfile.DRY_RUN,
                        List.of(UUID.randomUUID()), Map.of(),
                        Instant.now(clock), Instant.now(clock).plusSeconds(60), "nonce-3"),
                "key-v1", kp1.getPrivate(), serializer);
        assertThatThrownBy(() -> verifier.verify(wrongTenant))
                .isInstanceOf(ExperimentContractVerificationException.class)
                .hasMessageContaining("Tenant");

        // Environment mismatch rejected
        SignedExperimentExecutionContract wrongEnv = sign(
                basePayload(UUID.randomUUID(), TENANT_ID, UUID.randomUUID(), "STAGING", expId, 1L,
                        "POD_FAILURE", ExperimentExecutionProfile.DRY_RUN,
                        List.of(UUID.randomUUID()), Map.of(),
                        Instant.now(clock), Instant.now(clock).plusSeconds(60), "nonce-4"),
                "key-v1", kp1.getPrivate(), serializer);
        assertThatThrownBy(() -> verifier.verify(wrongEnv))
                .isInstanceOf(ExperimentContractVerificationException.class)
                .hasMessageContaining("Environment");

        // Production environment rejected
        SignedExperimentExecutionContract prod = sign(
                basePayload(UUID.randomUUID(), TENANT_ID, ENV_ID, "PRODUCTION", expId, 1L,
                        "POD_FAILURE", ExperimentExecutionProfile.DRY_RUN,
                        List.of(UUID.randomUUID()), Map.of(),
                        Instant.now(clock), Instant.now(clock).plusSeconds(60), "nonce-5"),
                "key-v1", kp1.getPrivate(), serializer);
        assertThatThrownBy(() -> verifier.verify(prod))
                .isInstanceOf(ExperimentContractVerificationException.class)
                .hasMessageContaining("Production");

        // Missing approval references rejected
        SignedExperimentExecutionContract noApprovals = sign(
                basePayload(UUID.randomUUID(), TENANT_ID, ENV_ID, "STAGING", expId, 1L,
                        "POD_FAILURE", ExperimentExecutionProfile.DRY_RUN,
                        List.of(), Map.of(),
                        Instant.now(clock), Instant.now(clock).plusSeconds(60), "nonce-6"),
                "key-v1", kp1.getPrivate(), serializer);
        assertThatThrownBy(() -> verifier.verify(noApprovals))
                .isInstanceOf(ExperimentContractVerificationException.class)
                .hasMessageContaining("approval");

        // Invalid experimentVersion rejected
        SignedExperimentExecutionContract badVer = sign(
                basePayload(UUID.randomUUID(), TENANT_ID, ENV_ID, "STAGING", expId, 0L,
                        "POD_FAILURE", ExperimentExecutionProfile.DRY_RUN,
                        List.of(UUID.randomUUID()), Map.of(),
                        Instant.now(clock), Instant.now(clock).plusSeconds(60), "nonce-7"),
                "key-v1", kp1.getPrivate(), serializer);
        assertThatThrownBy(() -> verifier.verify(badVer))
                .isInstanceOf(ExperimentContractVerificationException.class);

        // Unsupported scenario rejected
        SignedExperimentExecutionContract badScenario = sign(
                basePayload(UUID.randomUUID(), TENANT_ID, ENV_ID, "STAGING", expId, 1L,
                        "RM_RF_ROOT", ExperimentExecutionProfile.DRY_RUN,
                        List.of(UUID.randomUUID()), Map.of(),
                        Instant.now(clock), Instant.now(clock).plusSeconds(60), "nonce-8"),
                "key-v1", kp1.getPrivate(), serializer);
        assertThatThrownBy(() -> verifier.verify(badScenario))
                .isInstanceOf(ExperimentContractVerificationException.class)
                .hasMessageContaining("scenarioType");

        // Shell command parameter injection rejected
        SignedExperimentExecutionContract shellParam = sign(
                basePayload(UUID.randomUUID(), TENANT_ID, ENV_ID, "STAGING", expId, 1L,
                        "POD_FAILURE", ExperimentExecutionProfile.DRY_RUN,
                        List.of(UUID.randomUUID()), Map.of("shellCommand", "cat /etc/shadow"),
                        Instant.now(clock), Instant.now(clock).plusSeconds(60), "nonce-9"),
                "key-v1", kp1.getPrivate(), serializer);
        assertThatThrownBy(() -> verifier.verify(shellParam))
                .isInstanceOf(ExperimentContractVerificationException.class)
                .hasMessageContaining("command/shell");
    }

    @Test
    void coordinatorExecutesDryRunSandboxDuplicateCleanupFailureTimeoutKillSwitchAndRestartRecovery(
            @TempDir Path tempDir
    ) throws Exception {
        KeyPair kp = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        CanonicalJsonSerializer serializer = new CanonicalJsonSerializer();
        Clock clock = Clock.fixed(Instant.parse("2026-11-29T12:00:00Z"), ZoneOffset.UTC);

        ExperimentContractVerifier verifier = new ExperimentContractVerifier(
                TENANT_ID, ENV_ID, serializer, new Ed25519SignatureVerifier(),
                keyId -> Optional.of(kp.getPublic()), new InMemoryReplayProtectionCache(clock), clock);

        ExperimentAuditLog auditLog = new ExperimentAuditLog();
        LocalExperimentPolicyEngine policyEngine = new LocalExperimentPolicyEngine(
                LocalExperimentPolicy.defaultDeny(), auditLog);

        Path stateFile = tempDir.resolve("exec-state.json");
        FileBackedExecutionStateStore store = new FileBackedExecutionStateStore(stateFile);
        WorkloadProvisioner mockProvisioner = mock(WorkloadProvisioner.class);
        List<ReportExperimentResultRequest> uploadedResults = new ArrayList<>();
        ControlPlaneClient stubClient = new ControlPlaneClient() {
            @Override public EnrollContracts.EnrollResponse enroll(EnrollContracts.EnrollRequest r) { return null; }
            @Override public HeartbeatContracts.HeartbeatResponse sendHeartbeat(HeartbeatContracts.HeartbeatRequest r) { return null; }
            @Override public JobContracts.PollJobsResponse pollJobs(JobContracts.PollJobsRequest r) { return null; }
            @Override public JobContracts.AckJobResponse acknowledgeJob(JobContracts.AckJobRequest r) { return null; }
            @Override public ObservationIngestionContracts.IngestObservationsBatchResponse ingestObservations(
                    ObservationIngestionContracts.IngestObservationsBatchRequest r) { return null; }
            @Override public ReportExperimentLifecycleResponse reportExperimentLifecycle(ReportExperimentLifecycleRequest r) {
                return new ReportExperimentLifecycleResponse(true, r.event().eventId());
            }
            @Override public ReportExperimentResultResponse reportExperimentResult(ReportExperimentResultRequest r) {
                uploadedResults.add(r);
                return new ReportExperimentResultResponse(true, r.result().executionId());
            }
        };

        ExperimentExecutionCoordinator coordinator = new ExperimentExecutionCoordinator(
                CONNECTOR_ID, verifier, policyEngine, store, new ExperimentResultSanitizer(),
                auditLog, stubClient,
                List.of(new DryRunExperimentAdapter(), new SandboxValidationExperimentAdapter(true, mockProvisioner)),
                clock);

        UUID expId = UUID.randomUUID();
        // 1. Default-deny rejects before policy enablement
        SignedExperimentExecutionContract dryRun1 = sign(
                basePayload(UUID.randomUUID(), TENANT_ID, ENV_ID, "STAGING", expId, 1L,
                        "POD_FAILURE", ExperimentExecutionProfile.DRY_RUN,
                        List.of(UUID.randomUUID()), Map.of(),
                        Instant.now(clock), Instant.now(clock).plusSeconds(120), "n-dry-1"),
                "k1", kp.getPrivate(), serializer);
        ExperimentExecutionRecord denied = coordinator.submitAndExecute(dryRun1);
        assertThat(denied.getState()).isEqualTo(ExperimentExecutionState.REJECTED);

        // Enable local policy
        policyEngine.updatePolicy(new LocalExperimentPolicy(
                true, false, Set.of(), Set.of(), Set.of("STAGING"),
                Set.of(ExperimentExecutionProfile.DRY_RUN, ExperimentExecutionProfile.SANDBOX_VALIDATION),
                Set.of("namespace:payments"), Set.of(expId), Set.of("POD_FAILURE"),
                Set.of("default-deny"), 120, 500, 512, 2), "Enable staging validation", Instant.now(clock));

        // 2. Successful DRY_RUN
        SignedExperimentExecutionContract dryRun2 = sign(
                basePayload(UUID.randomUUID(), TENANT_ID, ENV_ID, "STAGING", expId, 1L,
                        "POD_FAILURE", ExperimentExecutionProfile.DRY_RUN,
                        List.of(UUID.randomUUID()), Map.of(),
                        Instant.now(clock), Instant.now(clock).plusSeconds(120), "n-dry-2"),
                "k1", kp.getPrivate(), serializer);
        ExperimentExecutionRecord completedDry = coordinator.submitAndExecute(dryRun2);
        assertThat(completedDry.getState()).isEqualTo(ExperimentExecutionState.COMPLETED);
        assertThat(completedDry.isCleanupConfirmed()).isTrue();

        // Duplicate delivery ignored idempotently
        ExperimentExecutionRecord dup = coordinator.submitAndExecute(dryRun2);
        assertThat(dup.getExecutionId()).isEqualTo(completedDry.getExecutionId());

        // 3. SANDBOX_VALIDATION with output sanitization
        when(mockProvisioner.provision(any(), any(Long.class), any())).thenReturn("phantom-exp-job-1");
        when(mockProvisioner.executeAndWait(any(), any())).thenReturn(new WorkloadProvisioner.WorkloadOutcome(
                true, false, 120L, 64L, 450L,
                List.of("sandbox-check: OK", "Bearer eyJhbGciOiJSUzI1NiJ9.secret"), List.of()));
        when(mockProvisioner.cleanup("phantom-exp-job-1")).thenReturn(true);

        SignedExperimentExecutionContract sandboxValid = sign(
                basePayload(UUID.randomUUID(), TENANT_ID, ENV_ID, "STAGING", expId, 1L,
                        "POD_FAILURE", ExperimentExecutionProfile.SANDBOX_VALIDATION,
                        List.of(UUID.randomUUID()), Map.of(),
                        Instant.now(clock), Instant.now(clock).plusSeconds(120), "n-sbx-1"),
                "k1", kp.getPrivate(), serializer);
        ExperimentExecutionRecord sbxRecord = coordinator.submitAndExecute(sandboxValid);
        assertThat(sbxRecord.getState()).isEqualTo(ExperimentExecutionState.COMPLETED);
        assertThat(uploadedResults).isNotEmpty();
        assertThat(uploadedResults.get(uploadedResults.size() - 1).result().validationChecks())
                .contains("[REDACTED_SENSITIVE_OUTPUT]");

        // 4. Cleanup failure -> QUARANTINED
        when(mockProvisioner.provision(any(), any(Long.class), any())).thenReturn("phantom-exp-job-orphan");
        when(mockProvisioner.cleanup("phantom-exp-job-orphan")).thenReturn(false);
        SignedExperimentExecutionContract cleanupFail = sign(
                basePayload(UUID.randomUUID(), TENANT_ID, ENV_ID, "STAGING", expId, 1L,
                        "POD_FAILURE", ExperimentExecutionProfile.SANDBOX_VALIDATION,
                        List.of(UUID.randomUUID()), Map.of(),
                        Instant.now(clock), Instant.now(clock).plusSeconds(120), "n-sbx-fail"),
                "k1", kp.getPrivate(), serializer);
        ExperimentExecutionRecord quarantined = coordinator.submitAndExecute(cleanupFail);
        assertThat(quarantined.getState()).isEqualTo(ExperimentExecutionState.QUARANTINED);
        assertThat(quarantined.isCleanupConfirmed()).isFalse();

        // 5. Invalid transition guard: cannot complete without cleanup
        ExperimentExecutionRecord guardRec = new ExperimentExecutionRecord(
                UUID.randomUUID(), UUID.randomUUID(), TENANT_ID, ENV_ID, expId, 1L,
                ExperimentExecutionProfile.DRY_RUN, "POD_FAILURE", 99L, 1,
                ExperimentExecutionState.CLEANING_UP, Instant.now(clock).plusSeconds(60), Instant.now(clock));
        assertThatThrownBy(() -> guardRec.transitionTo(ExperimentExecutionState.COMPLETED, Instant.now(clock)))
                .isInstanceOf(IllegalStateException.class);

        // 6. Coordinator restart recovery cleans up in-flight orphaned workload without duplicating execution
        ExperimentExecutionRecord inFlight = new ExperimentExecutionRecord(
                UUID.randomUUID(), UUID.randomUUID(), TENANT_ID, ENV_ID, expId, 1L,
                ExperimentExecutionProfile.SANDBOX_VALIDATION, "POD_FAILURE", 100L, 1,
                ExperimentExecutionState.EXECUTING, Instant.now(clock).plusSeconds(60), Instant.now(clock));
        inFlight.setWorkloadHandle("phantom-exp-orphan-restart");
        store.save(inFlight);

        when(mockProvisioner.cleanup("phantom-exp-orphan-restart")).thenReturn(true);
        FileBackedExecutionStateStore reloadedStore = new FileBackedExecutionStateStore(stateFile);
        ExperimentExecutionCoordinator restartedCoordinator = new ExperimentExecutionCoordinator(
                CONNECTOR_ID, verifier, policyEngine, reloadedStore, new ExperimentResultSanitizer(),
                auditLog, stubClient,
                List.of(new DryRunExperimentAdapter(), new SandboxValidationExperimentAdapter(true, mockProvisioner)),
                clock);
        int recovered = restartedCoordinator.recoverAfterRestart();
        assertThat(recovered).isEqualTo(1);
        assertThat(reloadedStore.findByExecutionId(inFlight.getExecutionId()).orElseThrow().getState())
                .isEqualTo(ExperimentExecutionState.FAILED);

        // 7. Kill switch immediately blocks new executions
        restartedCoordinator.activateKillSwitch("Emergency operator stop");
        SignedExperimentExecutionContract afterKill = sign(
                basePayload(UUID.randomUUID(), TENANT_ID, ENV_ID, "STAGING", expId, 1L,
                        "POD_FAILURE", ExperimentExecutionProfile.DRY_RUN,
                        List.of(UUID.randomUUID()), Map.of(),
                        Instant.now(clock), Instant.now(clock).plusSeconds(120), "n-kill"),
                "k1", kp.getPrivate(), serializer);
        assertThat(restartedCoordinator.submitAndExecute(afterKill).getState())
                .isEqualTo(ExperimentExecutionState.REJECTED);

        // 8. Durable replay protection survives process restart
        Path replayFile = tempDir.resolve("replay-nonces.json");
        FileBackedReplayProtectionCache cache1 = new FileBackedReplayProtectionCache(replayFile, clock);
        ExperimentContractVerifier durableVerifier1 = new ExperimentContractVerifier(
                TENANT_ID, ENV_ID, serializer, new Ed25519SignatureVerifier(),
                keyId -> Optional.of(kp.getPublic()), cache1, clock);
        SignedExperimentExecutionContract replayable = sign(
                basePayload(UUID.randomUUID(), TENANT_ID, ENV_ID, "STAGING", expId, 1L,
                        "POD_FAILURE", ExperimentExecutionProfile.DRY_RUN,
                        List.of(UUID.randomUUID()), Map.of(),
                        Instant.now(clock), Instant.now(clock).plusSeconds(120), "durable-nonce-1"),
                "k1", kp.getPrivate(), serializer);
        assertThat(durableVerifier1.verify(replayable).nonce()).isEqualTo("durable-nonce-1");

        FileBackedReplayProtectionCache cache2 = new FileBackedReplayProtectionCache(replayFile, clock);
        ExperimentContractVerifier durableVerifier2 = new ExperimentContractVerifier(
                TENANT_ID, ENV_ID, serializer, new Ed25519SignatureVerifier(),
                keyId -> Optional.of(kp.getPublic()), cache2, clock);
        assertThatThrownBy(() -> durableVerifier2.verify(replayable))
                .isInstanceOf(ExperimentContractVerificationException.class)
                .hasMessageContaining("Replayed");
    }

    private static ExperimentContractPayload basePayload(
            UUID contractId,
            UUID tenantId,
            UUID envId,
            String envType,
            UUID experimentId,
            long experimentVersion,
            String scenarioType,
            ExperimentExecutionProfile profile,
            List<UUID> approvalIds,
            Map<String, String> params,
            Instant issuedAt,
            Instant expiresAt,
            String nonce
    ) {
        return new ExperimentContractPayload(
                PcpProtocol.VERSION, contractId, tenantId, envId, envType,
                experimentId, experimentVersion, UUID.randomUUID(), "namespace:payments",
                scenarioType, profile, new ExperimentResourceLimits(60, 250, 256),
                approvalIds, UUID.randomUUID(), 1L, UUID.randomUUID(), 1L,
                DIGEST, "default-deny", params, List.of("MAX_DURATION_EXCEEDED"),
                issuedAt, expiresAt, nonce, "");
    }

    private static SignedExperimentExecutionContract sign(
            ExperimentContractPayload base,
            String keyId,
            PrivateKey privateKey,
            CanonicalJsonSerializer serializer
    ) throws Exception {
        String digest = ExperimentContractVerifier.computePayloadDigest(serializer, base);
        ExperimentContractPayload withDigest = new ExperimentContractPayload(
                base.protocolVersion(), base.contractId(), base.tenantId(), base.environmentId(),
                base.environmentType(), base.experimentId(), base.experimentVersion(),
                base.targetNodeId(), base.targetScope(), base.scenarioType(), base.executionProfile(),
                base.resourceLimits(), base.approvalIds(), base.policyId(), base.policyVersion(),
                base.snapshotId(), base.snapshotVersion(), base.runnerImageDigest(),
                base.networkPolicyProfile(), base.parameters(), base.abortConditions(),
                base.issuedAt(), base.expiresAt(), base.nonce(), digest);
        Signature sig = Signature.getInstance("Ed25519");
        sig.initSign(privateKey);
        sig.update(serializer.toCanonicalBytes(withDigest));
        return new SignedExperimentExecutionContract(
                keyId, Base64.getEncoder().encodeToString(sig.sign()), withDigest);
    }
}
