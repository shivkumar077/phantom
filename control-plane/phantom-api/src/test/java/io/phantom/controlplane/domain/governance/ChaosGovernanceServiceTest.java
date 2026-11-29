package io.phantom.controlplane.domain.governance;

import io.phantom.controlplane.domain.environment.EnvironmentStatus;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.environment.ExecutionEnvironmentRepository;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.ApprovalDecisionRequest;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.ApprovalResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.CreateExperimentRequest;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.ExecutionContractResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.ExperimentResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.PolicyEvaluationResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.RevokeApprovalRequest;
import io.phantom.controlplane.domain.identity.HumanPrincipal;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantRepository;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import io.phantom.controlplane.domain.topology.BlastRadiusAnalysisService;
import io.phantom.controlplane.domain.topology.ComponentLifecycleState;
import io.phantom.controlplane.domain.topology.ComponentType;
import io.phantom.controlplane.domain.topology.CriticalityLevel;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.ComponentExposureResponse;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.ComponentSummary;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.SeverityLabel;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.TopologyQualitySummary;
import io.phantom.controlplane.domain.topology.InfrastructureProvider;
import io.phantom.controlplane.domain.topology.RelationshipProvenance;
import io.phantom.controlplane.domain.topology.ScenarioFailureType;
import io.phantom.controlplane.domain.topology.SimulationRunRepository;
import io.phantom.controlplane.domain.topology.Topology;
import io.phantom.controlplane.domain.topology.TopologyLifecycleStatus;
import io.phantom.controlplane.domain.topology.TopologyNode;
import io.phantom.controlplane.domain.topology.TopologyNodeRepository;
import io.phantom.controlplane.domain.topology.TopologyNotFoundException;
import io.phantom.controlplane.domain.topology.TopologyRepository;
import io.phantom.controlplane.domain.topology.TopologySnapshot;
import io.phantom.controlplane.domain.topology.TopologySnapshotNode;
import io.phantom.controlplane.domain.topology.TopologySnapshotNodeRepository;
import io.phantom.controlplane.domain.topology.TopologySnapshotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChaosGovernanceServiceTest {

    @Mock private TenantRepository tenantRepository;
    @Mock private ExecutionEnvironmentRepository environmentRepository;
    @Mock private TopologyRepository topologyRepository;
    @Mock private TopologyNodeRepository nodeRepository;
    @Mock private TopologySnapshotRepository snapshotRepository;
    @Mock private TopologySnapshotNodeRepository snapshotNodeRepository;
    @Mock private SimulationRunRepository simulationRunRepository;
    @Mock private BlastRadiusAnalysisService blastRadiusService;
    @Mock private ExperimentSafetyPolicyRepository policyRepository;
    @Mock private ChaosExperimentRepository experimentRepository;
    @Mock private ExperimentVersionRepository versionRepository;
    @Mock private ExperimentPolicyEvaluationRepository evaluationRepository;
    @Mock private ExperimentApprovalRepository approvalRepository;
    @Mock private ExperimentExecutionContractRepository contractRepository;
    @Mock private ExperimentAuditEventRepository auditRepository;

    private ChaosGovernanceService service;

    private Tenant tenantA;
    private Tenant tenantB;
    private ExecutionEnvironment stagingEnv;
    private ExecutionEnvironment prodEnv;
    private Topology stagingTopology;
    private Topology prodTopology;
    private TopologySnapshot snapStaging;
    private TopologyNode targetPod;
    private HumanPrincipal alice;
    private HumanPrincipal bob;

    @BeforeEach
    void setUp() {
        service = new ChaosGovernanceService(
                tenantRepository, environmentRepository, topologyRepository, nodeRepository,
                snapshotRepository, snapshotNodeRepository, simulationRunRepository,
                blastRadiusService, policyRepository, experimentRepository, versionRepository,
                evaluationRepository, approvalRepository, contractRepository, auditRepository,
                Clock.systemUTC());

        tenantA = new Tenant(UUID.randomUUID(), "Acme", "acme", TenantStatus.ACTIVE);
        tenantB = new Tenant(UUID.randomUUID(), "Globex", "globex", TenantStatus.ACTIVE);
        Project projA = new Project(UUID.randomUUID(), tenantA, "Core", "core", null);
        stagingEnv = new ExecutionEnvironment(
                UUID.randomUUID(), tenantA, projA, "staging", EnvironmentType.STAGING, EnvironmentStatus.ACTIVE);
        prodEnv = new ExecutionEnvironment(
                UUID.randomUUID(), tenantA, projA, "prod", EnvironmentType.PRODUCTION, EnvironmentStatus.ACTIVE);
        stagingTopology = new Topology(
                UUID.randomUUID(), tenantA, projA, stagingEnv, "staging-graph", null, TopologyLifecycleStatus.ACTIVE);
        prodTopology = new Topology(
                UUID.randomUUID(), tenantA, projA, prodEnv, "prod-graph", null, TopologyLifecycleStatus.ACTIVE);

        snapStaging = new TopologySnapshot(
                UUID.randomUUID(), stagingTopology, 1L, RelationshipProvenance.OBSERVED, Map.of(), 1, 0);
        snapStaging.finalizeSnapshot();

        targetPod = new TopologyNode(
                UUID.randomUUID(), stagingTopology, "k8s://pod-1", "checkout-pod",
                ComponentType.CONTAINER, InfrastructureProvider.KUBERNETES, "us-east-1", null,
                ComponentLifecycleState.ACTIVE, CriticalityLevel.MEDIUM, Map.of(), Map.of());

        Set<String> allPerms = Set.of(
                "policy.read", "policy.manage",
                "experiment.create", "experiment.read", "experiment.evaluate",
                "experiment.approve", "experiment.reject", "experiment.revoke_approval",
                "experiment.authorize_execution", "audit.read");
        alice = new HumanPrincipal(UUID.randomUUID(), "https://idp.example", "sub-alice", "Alice", tenantA.getId(), allPerms);
        bob = new HumanPrincipal(UUID.randomUUID(), "https://idp.example", "sub-bob", "Bob", tenantA.getId(), allPerms);
    }

    @Test
    void enforcesDefaultDenyAndProhibitsProductionAndDurationBlastLimits() {
        ChaosExperiment exp = new ChaosExperiment(
                UUID.randomUUID(), stagingTopology, snapStaging.getId(), targetPod, null,
                "pod-test", null, ScenarioFailureType.POD_FAILURE, Map.of(),
                300, 10, "user:" + alice.userId(), null, null,
                Map.of("strategy", "restart"), List.of("MAX_DURATION_EXCEEDED"));

        when(topologyRepository.findByIdAndTenantId(stagingTopology.getId(), tenantA.getId()))
                .thenReturn(Optional.of(stagingTopology));
        when(experimentRepository.findByIdAndTopologyIdAndTenantId(exp.getId(), stagingTopology.getId(), tenantA.getId()))
                .thenReturn(Optional.of(exp));
        when(policyRepository.findByTenantIdAndEnvironmentIsNull(tenantA.getId())).thenReturn(Optional.empty());
        when(policyRepository.findByTenantIdAndEnvironmentId(tenantA.getId(), stagingEnv.getId()))
                .thenReturn(Optional.empty());
        when(snapshotNodeRepository.findAllBySnapshotId(snapStaging.getId()))
                .thenReturn(List.of(new TopologySnapshotNode(UUID.randomUUID(), snapStaging, targetPod)));
        when(blastRadiusService.evaluateComponentExposure(any(), eq(stagingTopology.getId()), eq(targetPod.getId())))
                .thenReturn(exposure(25.0, SeverityLabel.MODERATE, 2, false));
        when(evaluationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(experimentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // 1. Default-deny when no policy exists
        PolicyEvaluationResponse defaultDeny = service.evaluatePolicyAndRisk(
                alice, stagingTopology.getId(), exp.getId());
        assertThat(defaultDeny.decision()).isEqualTo("DENY");
        assertThat(defaultDeny.blockingReasons()).anyMatch(r -> r.contains("default-deny"));

        // 2. Production prohibited + duration exceeded
        ExperimentSafetyPolicy prodPolicy = new ExperimentSafetyPolicy(
                UUID.randomUUID(), tenantA, prodEnv, true, true,
                List.of("STAGING"), List.of("POD_FAILURE"), List.of("CONTAINER"), List.of(), List.of(),
                60, 5, new BigDecimal("50.00"), 1, false, true, false, true);
        ChaosExperiment prodExp = new ChaosExperiment(
                UUID.randomUUID(), prodTopology, snapStaging.getId(), targetPod, null,
                "prod-test", null, ScenarioFailureType.POD_FAILURE, Map.of(),
                300, 10, "user:" + alice.userId(), null, null, Map.of(), List.of());

        when(topologyRepository.findByIdAndTenantId(prodTopology.getId(), tenantA.getId()))
                .thenReturn(Optional.of(prodTopology));
        when(experimentRepository.findByIdAndTopologyIdAndTenantId(prodExp.getId(), prodTopology.getId(), tenantA.getId()))
                .thenReturn(Optional.of(prodExp));
        when(policyRepository.findByTenantIdAndEnvironmentId(tenantA.getId(), prodEnv.getId()))
                .thenReturn(Optional.of(prodPolicy));
        when(blastRadiusService.evaluateComponentExposure(any(), eq(prodTopology.getId()), eq(targetPod.getId())))
                .thenReturn(exposure(25.0, SeverityLabel.MODERATE, 2, false));

        PolicyEvaluationResponse prodDeny = service.evaluatePolicyAndRisk(
                alice, prodTopology.getId(), prodExp.getId());
        assertThat(prodDeny.decision()).isEqualTo("DENY");
        assertThat(prodDeny.blockingReasons()).anyMatch(r -> r.contains("PRODUCTION"));
        assertThat(prodDeny.blockingReasons()).anyMatch(r -> r.contains("duration"));
        assertThat(prodDeny.blockingReasons()).anyMatch(r -> r.contains("recovery plan"));
    }

    @Test
    void enforcesApprovalWorkflowSelfApprovalRevocationVersionBumpAndForbidsExecuting() {
        ExperimentSafetyPolicy policy = new ExperimentSafetyPolicy(
                UUID.randomUUID(), tenantA, stagingEnv, true, true,
                List.of("STAGING"), List.of("POD_FAILURE"), List.of("CONTAINER"), List.of(), List.of(),
                120, 10, new BigDecimal("60.00"), 1, false, true, false, true);

        ChaosExperiment exp = new ChaosExperiment(
                UUID.randomUUID(), stagingTopology, snapStaging.getId(), targetPod, null,
                "staging-pod", null, ScenarioFailureType.POD_FAILURE, Map.of(),
                60, 5, "user:" + alice.userId(), null, null,
                Map.of("strategy", "restart"), List.of("MAX_DURATION_EXCEEDED"));

        when(topologyRepository.findByIdAndTenantId(stagingTopology.getId(), tenantA.getId()))
                .thenReturn(Optional.of(stagingTopology));
        when(experimentRepository.findByIdAndTopologyIdAndTenantId(exp.getId(), stagingTopology.getId(), tenantA.getId()))
                .thenReturn(Optional.of(exp));
        when(policyRepository.findByTenantIdAndEnvironmentIsNull(tenantA.getId())).thenReturn(Optional.empty());
        when(policyRepository.findByTenantIdAndEnvironmentId(tenantA.getId(), stagingEnv.getId()))
                .thenReturn(Optional.of(policy));
        when(snapshotNodeRepository.findAllBySnapshotId(snapStaging.getId()))
                .thenReturn(List.of(new TopologySnapshotNode(UUID.randomUUID(), snapStaging, targetPod)));
        when(blastRadiusService.evaluateComponentExposure(any(), eq(stagingTopology.getId()), eq(targetPod.getId())))
                .thenReturn(exposure(25.0, SeverityLabel.MODERATE, 1, false));
        when(evaluationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(experimentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PolicyEvaluationResponse eval = service.evaluatePolicyAndRisk(
                alice, stagingTopology.getId(), exp.getId());
        assertThat(eval.decision()).isEqualTo("ALLOW");

        when(evaluationRepository.findTopByExperimentIdAndTenantIdOrderByEvaluatedAtDesc(exp.getId(), tenantA.getId()))
                .thenReturn(Optional.of(new ExperimentPolicyEvaluation(
                        eval.id(), tenantA.getId(), exp.getId(), 1L, policy.getId(), 1L,
                        "ALLOW", new BigDecimal("25.0"), CriticalityLevel.MEDIUM,
                        List.of(), List.of(), List.of(), Instant.now())));

        service.requestApproval(alice, stagingTopology.getId(), exp.getId());
        assertThat(exp.getLifecycleState()).isEqualTo(ExperimentLifecycleState.AWAITING_APPROVAL);

        // Self-approval rejected
        assertThatThrownBy(() -> service.decideApproval(
                alice, stagingTopology.getId(), exp.getId(),
                new ApprovalDecisionRequest("APPROVED", "lgtm", "SINGLE",
                        Instant.now().plusSeconds(3600))))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("self-approve");

        // Bob approves
        ExperimentApproval bobApproval = new ExperimentApproval(
                UUID.randomUUID(), tenantA.getId(), exp.getId(), 1L,
                "user:" + bob.userId(), "APPROVED", "approved", "SINGLE",
                Instant.now().plusSeconds(3600), Instant.now());
        when(approvalRepository.save(any())).thenReturn(bobApproval);
        when(approvalRepository.findAllByExperimentIdAndExperimentVersionAndTenantId(
                exp.getId(), 1L, tenantA.getId())).thenReturn(List.of(bobApproval));

        ApprovalResponse approved = service.decideApproval(
                bob, stagingTopology.getId(), exp.getId(),
                new ApprovalDecisionRequest("APPROVED", "approved", "SINGLE",
                        Instant.now().plusSeconds(3600)));
        assertThat(exp.getLifecycleState()).isEqualTo(ExperimentLifecycleState.APPROVED);

        // Issue immutable GOVERNANCE_ONLY contract
        when(snapshotRepository.findByIdAndTopologyIdAndTenantId(
                snapStaging.getId(), stagingTopology.getId(), tenantA.getId()))
                .thenReturn(Optional.of(snapStaging));
        when(contractRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ExecutionContractResponse contract = service.authorizeExecutionContract(
                alice, stagingTopology.getId(), exp.getId());
        assertThat(contract.governanceMode()).isEqualTo("GOVERNANCE_ONLY");
        assertThat(exp.getLifecycleState()).isEqualTo(ExperimentLifecycleState.READY_FOR_EXECUTION);

        // EXECUTING cannot be entered in M9.2
        assertThatThrownBy(() -> exp.transitionTo(ExperimentLifecycleState.EXECUTING))
                .isInstanceOf(IllegalStateException.class);

        // Revoking approval reverts READY_FOR_EXECUTION -> AWAITING_APPROVAL
        when(approvalRepository.findByIdAndExperimentIdAndTenantId(
                bobApproval.getId(), exp.getId(), tenantA.getId())).thenReturn(Optional.of(bobApproval));
        service.revokeApproval(bob, stagingTopology.getId(), exp.getId(), bobApproval.getId(),
                new RevokeApprovalRequest("window closed"));
        assertThat(exp.getLifecycleState()).isEqualTo(ExperimentLifecycleState.AWAITING_APPROVAL);

        // Material edit bumps version and invalidates prior approvals
        ExperimentResponse bumped = service.updateParametersAndInvalidateApprovals(
                alice, stagingTopology.getId(), exp.getId(), Map.of("ignoreRedundancy", "true"), 45, 3);
        assertThat(bumped.experimentVersion()).isEqualTo(2L);
        assertThat(bumped.lifecycleState()).isEqualTo(ExperimentLifecycleState.DRAFT);
    }

    @Test
    void enforcesCrossTenantIsolationAndAuditImmutability() {
        HumanPrincipal tenantBUser = new HumanPrincipal(
                UUID.randomUUID(), "https://idp.example", "sub-b", "Tenant B User",
                tenantB.getId(), Set.of("experiment.read"));
        when(topologyRepository.findByIdAndTenantId(stagingTopology.getId(), tenantB.getId()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getExperiment(tenantBUser, stagingTopology.getId(), UUID.randomUUID()))
                .isInstanceOf(TopologyNotFoundException.class);

        ExperimentAuditEvent audit = new ExperimentAuditEvent(
                UUID.randomUUID(), tenantA.getId(), UUID.randomUUID(), 1L,
                "CREATED", "actor", null, "PROPOSED", "created", Map.of(), Instant.now());
        assertThatThrownBy(audit::guardImmutable).isInstanceOf(IllegalStateException.class);
    }

    private ComponentExposureResponse exposure(double score, SeverityLabel label, int direct, boolean stale) {
        return new ComponentExposureResponse(
                stagingTopology.getId(),
                new ComponentSummary(targetPod.getId(), "k8s://pod-1", "checkout-pod",
                        ComponentType.CONTAINER, CriticalityLevel.MEDIUM, ComponentLifecycleState.ACTIVE),
                score, label, direct, 0, 0, 0, stale,
                new TopologyQualitySummary(1L, snapStaging.getId(), 1L, false, stale ? 1 : 0, 0, 0),
                List.of(), Instant.now());
    }
}
