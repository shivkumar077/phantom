package io.phantom.controlplane.domain.governance;

import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.environment.ExecutionEnvironmentRepository;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.ApprovalDecisionRequest;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.ApprovalResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.AuditEventResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.CreateExperimentRequest;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.ExecutionContractResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.ExperimentResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.PolicyEvaluationResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.RevokeApprovalRequest;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.SafetyPolicyResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.UpsertSafetyPolicyRequest;
import io.phantom.controlplane.domain.identity.HumanPrincipal;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantRepository;
import io.phantom.controlplane.domain.topology.BlastRadiusAnalysisService;
import io.phantom.controlplane.domain.topology.ComponentLifecycleState;
import io.phantom.controlplane.domain.topology.CriticalityLevel;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.ComponentExposureResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.ScenarioParameterValidator;
import io.phantom.controlplane.domain.topology.SimulationRun;
import io.phantom.controlplane.domain.topology.SimulationRunRepository;
import io.phantom.controlplane.domain.topology.SnapshotStatus;
import io.phantom.controlplane.domain.topology.Topology;
import io.phantom.controlplane.domain.topology.TopologyMetadataSanitizer;
import io.phantom.controlplane.domain.topology.TopologyNode;
import io.phantom.controlplane.domain.topology.TopologyNodeRepository;
import io.phantom.controlplane.domain.topology.TopologyNotFoundException;
import io.phantom.controlplane.domain.topology.TopologyRepository;
import io.phantom.controlplane.domain.topology.TopologySnapshot;
import io.phantom.controlplane.domain.topology.TopologySnapshotNode;
import io.phantom.controlplane.domain.topology.TopologySnapshotNodeRepository;
import io.phantom.controlplane.domain.topology.TopologySnapshotRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Governance, safety policy evaluation, risk assessment, approval workflow, and
 * execution-contract authorization service for future chaos experiments.
 * Enforces verified {@link HumanPrincipal} RBAC permissions at every service boundary.
 */
@Service
public class ChaosGovernanceService {

    private final TenantRepository tenantRepository;
    private final ExecutionEnvironmentRepository environmentRepository;
    private final TopologyRepository topologyRepository;
    private final TopologyNodeRepository nodeRepository;
    private final TopologySnapshotRepository snapshotRepository;
    private final TopologySnapshotNodeRepository snapshotNodeRepository;
    private final SimulationRunRepository simulationRunRepository;
    private final BlastRadiusAnalysisService blastRadiusService;
    private final ExperimentSafetyPolicyRepository policyRepository;
    private final ChaosExperimentRepository experimentRepository;
    private final ExperimentVersionRepository versionRepository;
    private final ExperimentPolicyEvaluationRepository evaluationRepository;
    private final ExperimentApprovalRepository approvalRepository;
    private final ExperimentExecutionContractRepository contractRepository;
    private final ExperimentAuditEventRepository auditRepository;
    private final Clock clock;

    @Autowired
    public ChaosGovernanceService(
            TenantRepository tenantRepository,
            ExecutionEnvironmentRepository environmentRepository,
            TopologyRepository topologyRepository,
            TopologyNodeRepository nodeRepository,
            TopologySnapshotRepository snapshotRepository,
            TopologySnapshotNodeRepository snapshotNodeRepository,
            SimulationRunRepository simulationRunRepository,
            BlastRadiusAnalysisService blastRadiusService,
            ExperimentSafetyPolicyRepository policyRepository,
            ChaosExperimentRepository experimentRepository,
            ExperimentVersionRepository versionRepository,
            ExperimentPolicyEvaluationRepository evaluationRepository,
            ExperimentApprovalRepository approvalRepository,
            ExperimentExecutionContractRepository contractRepository,
            ExperimentAuditEventRepository auditRepository
    ) {
        this(tenantRepository, environmentRepository, topologyRepository, nodeRepository,
                snapshotRepository, snapshotNodeRepository, simulationRunRepository,
                blastRadiusService, policyRepository, experimentRepository, versionRepository,
                evaluationRepository, approvalRepository, contractRepository, auditRepository,
                Clock.systemUTC());
    }

    ChaosGovernanceService(
            TenantRepository tenantRepository,
            ExecutionEnvironmentRepository environmentRepository,
            TopologyRepository topologyRepository,
            TopologyNodeRepository nodeRepository,
            TopologySnapshotRepository snapshotRepository,
            TopologySnapshotNodeRepository snapshotNodeRepository,
            SimulationRunRepository simulationRunRepository,
            BlastRadiusAnalysisService blastRadiusService,
            ExperimentSafetyPolicyRepository policyRepository,
            ChaosExperimentRepository experimentRepository,
            ExperimentVersionRepository versionRepository,
            ExperimentPolicyEvaluationRepository evaluationRepository,
            ExperimentApprovalRepository approvalRepository,
            ExperimentExecutionContractRepository contractRepository,
            ExperimentAuditEventRepository auditRepository,
            Clock clock
    ) {
        this.tenantRepository = tenantRepository;
        this.environmentRepository = environmentRepository;
        this.topologyRepository = topologyRepository;
        this.nodeRepository = nodeRepository;
        this.snapshotRepository = snapshotRepository;
        this.snapshotNodeRepository = snapshotNodeRepository;
        this.simulationRunRepository = simulationRunRepository;
        this.blastRadiusService = blastRadiusService;
        this.policyRepository = policyRepository;
        this.experimentRepository = experimentRepository;
        this.versionRepository = versionRepository;
        this.evaluationRepository = evaluationRepository;
        this.approvalRepository = approvalRepository;
        this.contractRepository = contractRepository;
        this.auditRepository = auditRepository;
        this.clock = clock;
    }

    @Transactional
    public SafetyPolicyResponse upsertPolicy(
            HumanPrincipal principal,
            UUID environmentId,
            UpsertSafetyPolicyRequest request
    ) {
        requirePermission(principal, "policy.manage");
        Tenant tenant = tenantRepository.findById(principal.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException("Tenant not found: " + principal.tenantId()));
        ExecutionEnvironment env = null;
        Optional<ExperimentSafetyPolicy> existing;
        if (environmentId != null) {
            env = environmentRepository.findByIdAndTenantId(environmentId, principal.tenantId())
                    .orElseThrow(() -> new TopologyNotFoundException("Environment not found: " + environmentId));
            existing = policyRepository.findByTenantIdAndEnvironmentId(principal.tenantId(), environmentId);
        } else {
            existing = policyRepository.findByTenantIdAndEnvironmentIsNull(principal.tenantId());
        }

        ExperimentSafetyPolicy policy;
        if (existing.isPresent()) {
            policy = existing.get();
            policy.updatePolicy(
                    request.enabled(), request.prohibitProduction(),
                    request.allowedEnvironmentTypes(), request.allowedFailureTypes(),
                    request.allowedComponentTypes(), request.restrictedComponentTypes(),
                    request.excludedResourceIds(), request.maxDurationSeconds(),
                    request.maxAffectedResources(), request.maxBlastRadiusScore(),
                    request.minApprovers(), request.allowSelfApproval(),
                    request.requireRecoveryPlan(), request.requireMaintenanceWindow(),
                    request.blockStaleTopology());
        } else {
            policy = new ExperimentSafetyPolicy(
                    UUID.randomUUID(), tenant, env, request.enabled(), request.prohibitProduction(),
                    request.allowedEnvironmentTypes(), request.allowedFailureTypes(),
                    request.allowedComponentTypes(), request.restrictedComponentTypes(),
                    request.excludedResourceIds(), request.maxDurationSeconds(),
                    request.maxAffectedResources(), request.maxBlastRadiusScore(),
                    request.minApprovers(), request.allowSelfApproval(),
                    request.requireRecoveryPlan(), request.requireMaintenanceWindow(),
                    request.blockStaleTopology());
        }
        return toPolicyResponse(policyRepository.save(policy));
    }

    @Transactional
    public ExperimentResponse createExperiment(
            HumanPrincipal principal,
            UUID topologyId,
            CreateExperimentRequest request
    ) {
        requirePermission(principal, "experiment.create");
        Topology topology = requireTenantTopology(principal, topologyId);
        TopologySnapshot snapshot = snapshotRepository
                .findByIdAndTopologyIdAndTenantId(request.snapshotId(), topologyId, principal.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Snapshot " + request.snapshotId() + " not found in topology " + topologyId));
        if (snapshot.getSnapshotStatus() != SnapshotStatus.FINALIZED) {
            throw new IllegalStateException("Experiment must reference a FINALIZED immutable snapshot");
        }

        TopologyNode targetNode = nodeRepository
                .findByIdAndTopologyIdAndTenantId(request.targetNodeId(), topologyId, principal.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Target component " + request.targetNodeId() + " not found in topology " + topologyId));

        if (request.simulationRunId() != null) {
            SimulationRun simRun = simulationRunRepository
                    .findByIdAndTopologyIdAndTenantId(request.simulationRunId(), topologyId, principal.tenantId())
                    .orElseThrow(() -> new TopologyNotFoundException(
                            "Simulation run " + request.simulationRunId() + " not found"));
            if (!Objects.equals(simRun.getSnapshotId(), snapshot.getId())) {
                throw new IllegalArgumentException(
                        "Simulation run snapshot does not match experiment snapshot " + snapshot.getId());
            }
        }

        Map<String, String> validatedParams = ScenarioParameterValidator.validateAndNormalize(
                request.failureType(), targetNode.getId(), request.parameters());
        Map<String, String> sanitizedRecovery = TopologyMetadataSanitizer.sanitize(
                request.recoveryPlan(), "recoveryPlan");

        List<String> abortConditions = (request.abortConditions() == null || request.abortConditions().isEmpty())
                ? List.of(
                        AbortConditionType.MAX_DURATION_EXCEEDED.name(),
                        AbortConditionType.PREDICTED_IMPACT_EXCEEDED.name(),
                        AbortConditionType.APPROVAL_REVOKED.name(),
                        AbortConditionType.CUSTOMER_CANCELLATION.name(),
                        AbortConditionType.CONNECTOR_DISCONNECTED.name())
                : request.abortConditions().stream().map(Enum::name).distinct().toList();

        String verifiedCreator = actorIdentity(principal);
        ChaosExperiment experiment = new ChaosExperiment(
                UUID.randomUUID(),
                topology,
                snapshot.getId(),
                targetNode,
                request.simulationRunId(),
                request.name(),
                request.description(),
                request.failureType(),
                validatedParams,
                request.requestedDurationSeconds(),
                request.requestedBlastRadiusLimit(),
                verifiedCreator,
                request.maintenanceWindowStart(),
                request.maintenanceWindowEnd(),
                sanitizedRecovery,
                abortConditions
        );
        experimentRepository.save(experiment);
        versionRepository.save(new ExperimentVersion(UUID.randomUUID(), experiment, Instant.now(clock)));
        recordAudit(experiment, "EXPERIMENT_CREATED", verifiedCreator, null,
                experiment.getLifecycleState().name(), "Experiment proposal created", Map.of());

        return toExperimentResponse(experiment);
    }

    @Transactional(readOnly = true)
    public List<ExperimentResponse> listExperiments(HumanPrincipal principal, UUID topologyId) {
        requirePermission(principal, "experiment.read");
        requireTenantTopology(principal, topologyId);
        return experimentRepository.findAllByTopologyIdAndTenantIdOrderByCreatedAtDesc(
                        topologyId, principal.tenantId())
                .stream()
                .map(ChaosGovernanceService::toExperimentResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ExperimentResponse getExperiment(HumanPrincipal principal, UUID topologyId, UUID experimentId) {
        requirePermission(principal, "experiment.read");
        return toExperimentResponse(requireTenantExperiment(principal, topologyId, experimentId));
    }

    @Transactional
    public PolicyEvaluationResponse evaluatePolicyAndRisk(
            HumanPrincipal principal,
            UUID topologyId,
            UUID experimentId
    ) {
        requirePermission(principal, "experiment.create");
        ChaosExperiment experiment = requireTenantExperiment(principal, topologyId, experimentId);
        ExperimentLifecycleState fromState = experiment.getLifecycleState();
        if (fromState == ExperimentLifecycleState.PROPOSED || fromState == ExperimentLifecycleState.DRAFT) {
            experiment.transitionTo(ExperimentLifecycleState.VALIDATING);
        } else if (fromState != ExperimentLifecycleState.VALIDATING) {
            throw new IllegalStateException(
                    "Policy evaluation requires DRAFT, PROPOSED, or VALIDATING state, was " + fromState);
        }

        List<String> blockingReasons = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<String> riskFactors = new ArrayList<>();

        ResolvedPolicy resolved = resolveEffectivePolicy(
                principal.tenantId(), experiment.getEnvironment().getId(), warnings);
        if (resolved.policy == null) {
            blockingReasons.add("No enabled safety policy configured for tenant/environment (default-deny)");
        }

        List<TopologySnapshotNode> snapNodes = snapshotNodeRepository.findAllBySnapshotId(experiment.getSnapshotId());
        TopologySnapshotNode snapTarget = snapNodes.stream()
                .filter(n -> Objects.equals(n.getNodeId(), experiment.getTargetNode().getId()))
                .findFirst()
                .orElse(null);
        if (snapTarget == null) {
            blockingReasons.add("Target component does not exist in selected topology snapshot");
        }

        AuthorizedTenantContext analysisCtx = new AuthorizedTenantContext(
                principal.tenantId(), experiment.getEnvironment().getId(), principal.userId());
        ComponentExposureResponse exposure = blastRadiusService.evaluateComponentExposure(
                analysisCtx, topologyId, experiment.getTargetNode().getId());
        double riskScoreValue = exposure.rawExposureScore();
        CriticalityLevel riskClass = switch (exposure.severityLabel()) {
            case CRITICAL -> CriticalityLevel.CRITICAL;
            case HIGH -> CriticalityLevel.HIGH;
            case MODERATE -> CriticalityLevel.MEDIUM;
            case LOW -> CriticalityLevel.LOW;
        };

        riskFactors.add("EXPOSURE_SCORE=" + riskScoreValue);
        riskFactors.add("DIRECT_DEPENDANTS=" + exposure.directDependantsCount());
        riskFactors.add("INDIRECT_DEPENDANTS=" + exposure.indirectDependantsCount());
        riskFactors.add("CRITICAL_APPS_REACHABLE=" + exposure.criticalApplicationsReachable());

        if (experiment.getSimulationRunId() != null) {
            Optional<SimulationRun> simOpt = simulationRunRepository.findByIdAndTopologyIdAndTenantId(
                    experiment.getSimulationRunId(), topologyId, principal.tenantId());
            if (simOpt.isEmpty() || !Objects.equals(simOpt.get().getSnapshotId(), experiment.getSnapshotId())) {
                blockingReasons.add("Referenced simulation run is missing or targets a different snapshot");
            }
        } else {
            warnings.add("No M9.1 simulation run attached; risk assessed via M8.3 graph exposure only");
        }

        boolean staleOrIncomplete = exposure.uncertainDueToStaleTopology()
                || exposure.topologyQuality().latestReconciliationPartial()
                || (snapTarget != null && (snapTarget.getLifecycleState() == ComponentLifecycleState.STALE
                || snapTarget.getLifecycleState() == ComponentLifecycleState.MISSING));
        if (staleOrIncomplete) {
            riskFactors.add("STALE_OR_PARTIAL_TOPOLOGY=true");
            warnings.add("Topology contains stale/missing components or partial reconciliation data");
        }

        if (resolved.policy != null) {
            if (resolved.prohibitProduction && experiment.getEnvironment().getEnvironmentType() == EnvironmentType.PRODUCTION) {
                blockingReasons.add("Safety policy prohibits chaos experiments in PRODUCTION environments");
            }
            if (!resolved.allowedEnvTypes.isEmpty()
                    && !resolved.allowedEnvTypes.contains(experiment.getEnvironment().getEnvironmentType().name())) {
                blockingReasons.add("Environment type " + experiment.getEnvironment().getEnvironmentType()
                        + " is not in policy allowedEnvironmentTypes");
            }
            if (!resolved.allowedFailureTypes.isEmpty()
                    && !resolved.allowedFailureTypes.contains(experiment.getFailureType().name())) {
                blockingReasons.add("Failure type " + experiment.getFailureType() + " is not permitted by policy");
            }
            String targetType = experiment.getTargetNode().getComponentType().name();
            if (!resolved.allowedComponentTypes.isEmpty() && !resolved.allowedComponentTypes.contains(targetType)) {
                blockingReasons.add("Target component type " + targetType + " is not in policy allowlist");
            }
            if (resolved.restrictedComponentTypes.contains(targetType)) {
                blockingReasons.add("Target component type " + targetType + " is restricted by safety policy");
            }
            if (resolved.excludedResourceIds.contains(experiment.getTargetNode().getExternalResourceId())) {
                blockingReasons.add("Target resource is explicitly excluded by customer safety policy");
            }
            if (experiment.getRequestedDurationSeconds() > resolved.maxDurationSeconds) {
                blockingReasons.add("Requested duration (" + experiment.getRequestedDurationSeconds()
                        + "s) exceeds policy limit (" + resolved.maxDurationSeconds + "s)");
            }
            int predictedAffected = exposure.directDependantsCount() + exposure.indirectDependantsCount();
            if (predictedAffected > resolved.maxAffectedResources
                    || experiment.getRequestedBlastRadiusLimit() > resolved.maxAffectedResources) {
                blockingReasons.add("Blast-radius limit or predicted affected resources (" + predictedAffected
                        + ") exceeds policy maxAffectedResources (" + resolved.maxAffectedResources + ")");
            }
            if (BigDecimal.valueOf(riskScoreValue).compareTo(resolved.maxBlastRadiusScore) > 0) {
                blockingReasons.add("Calculated risk score (" + riskScoreValue
                        + ") exceeds policy maxBlastRadiusScore (" + resolved.maxBlastRadiusScore + ")");
            }
            if (resolved.requireRecoveryPlan && experiment.getRecoveryPlan().isEmpty()) {
                blockingReasons.add("Safety policy requires a structured recovery plan");
            }
            if (resolved.requireMaintenanceWindow
                    && (experiment.getMaintenanceWindowStart() == null || experiment.getMaintenanceWindowEnd() == null)) {
                blockingReasons.add("Safety policy requires a scheduled maintenance window");
            }
            if (resolved.blockStaleTopology && staleOrIncomplete) {
                blockingReasons.add("Safety policy blocks experiments on stale or incomplete topology");
            }
        }

        String decision = blockingReasons.isEmpty() ? "ALLOW" : "DENY";
        BigDecimal scoreBd = BigDecimal.valueOf(riskScoreValue);
        experiment.recordRiskAssessment(scoreBd, riskClass);
        if ("DENY".equals(decision)) {
            experiment.transitionTo(ExperimentLifecycleState.REJECTED);
        }
        experimentRepository.save(experiment);

        ExperimentPolicyEvaluation eval = evaluationRepository.save(new ExperimentPolicyEvaluation(
                UUID.randomUUID(),
                principal.tenantId(),
                experiment.getId(),
                experiment.getExperimentVersion(),
                resolved.policy != null ? resolved.policy.getId() : null,
                resolved.policy != null ? resolved.policy.getPolicyVersion() : null,
                decision,
                scoreBd,
                riskClass,
                blockingReasons,
                warnings,
                riskFactors,
                Instant.now(clock)
        ));

        recordAudit(experiment, "POLICY_EVALUATED", actorIdentity(principal),
                fromState.name(), experiment.getLifecycleState().name(),
                "Policy evaluation decision=" + decision + ", riskScore=" + riskScoreValue, Map.of());

        return toEvaluationResponse(eval);
    }

    @Transactional(readOnly = true)
    public PolicyEvaluationResponse getLatestRiskAssessment(
            HumanPrincipal principal,
            UUID topologyId,
            UUID experimentId
    ) {
        requirePermission(principal, "experiment.read");
        requireTenantExperiment(principal, topologyId, experimentId);
        ExperimentPolicyEvaluation eval = evaluationRepository
                .findTopByExperimentIdAndTenantIdOrderByEvaluatedAtDesc(experimentId, principal.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "No risk assessment recorded for experiment " + experimentId));
        return toEvaluationResponse(eval);
    }

    @Transactional
    public ExperimentResponse requestApproval(
            HumanPrincipal principal,
            UUID topologyId,
            UUID experimentId
    ) {
        requirePermission(principal, "experiment.create");
        ChaosExperiment experiment = requireTenantExperiment(principal, topologyId, experimentId);
        ExperimentPolicyEvaluation eval = evaluationRepository
                .findTopByExperimentIdAndTenantIdOrderByEvaluatedAtDesc(experimentId, principal.tenantId())
                .orElseThrow(() -> new IllegalStateException(
                        "Policy and risk evaluation must pass before requesting approval"));
        if (eval.getExperimentVersion() != experiment.getExperimentVersion() || !"ALLOW".equals(eval.getDecision())) {
            throw new IllegalStateException(
                    "Experiment version " + experiment.getExperimentVersion()
                            + " does not have an ALLOW policy evaluation");
        }

        ExperimentLifecycleState fromState = experiment.getLifecycleState();
        experiment.transitionTo(ExperimentLifecycleState.AWAITING_APPROVAL);
        experimentRepository.save(experiment);
        recordAudit(experiment, "APPROVAL_REQUESTED", actorIdentity(principal),
                fromState.name(), ExperimentLifecycleState.AWAITING_APPROVAL.name(),
                "Submitted for approval", Map.of());
        return toExperimentResponse(experiment);
    }

    @Transactional
    public ApprovalResponse decideApproval(
            HumanPrincipal principal,
            UUID topologyId,
            UUID experimentId,
            ApprovalDecisionRequest request
    ) {
        String decision = request.decision().trim().toUpperCase();
        if ("APPROVED".equals(decision)) {
            requirePermission(principal, "experiment.approve");
        } else if ("REJECTED".equals(decision)) {
            requirePermission(principal, "experiment.reject");
        } else {
            throw new IllegalArgumentException("Approval decision must be APPROVED or REJECTED");
        }

        ChaosExperiment experiment = requireTenantExperiment(principal, topologyId, experimentId);
        if (experiment.getLifecycleState() != ExperimentLifecycleState.AWAITING_APPROVAL) {
            throw new IllegalStateException(
                    "Approvals can only be recorded in AWAITING_APPROVAL state, was "
                            + experiment.getLifecycleState());
        }
        Instant now = Instant.now(clock);
        if (!request.expiresAt().isAfter(now)) {
            throw new IllegalArgumentException("Approval expiresAt must be in the future");
        }

        ResolvedPolicy resolved = resolveEffectivePolicy(
                principal.tenantId(), experiment.getEnvironment().getId(), new ArrayList<>());
        if (resolved.policy == null) {
            throw new IllegalStateException("No active safety policy found");
        }

        String verifiedApprover = actorIdentity(principal);
        if (!resolved.allowSelfApproval && verifiedApprover.equalsIgnoreCase(experiment.getCreatorIdentity())) {
            throw new SecurityException("Experiment creator cannot self-approve under active safety policy");
        }

        ExperimentApproval approval = approvalRepository.save(new ExperimentApproval(
                UUID.randomUUID(),
                principal.tenantId(),
                experiment.getId(),
                experiment.getExperimentVersion(),
                verifiedApprover,
                decision,
                request.comments(),
                request.approvalScope() != null ? request.approvalScope() : "SINGLE_EXECUTION",
                request.expiresAt(),
                now
        ));

        ExperimentLifecycleState fromState = experiment.getLifecycleState();
        if ("REJECTED".equals(decision)) {
            experiment.transitionTo(ExperimentLifecycleState.REJECTED);
            experimentRepository.save(experiment);
        } else {
            long validCount = approvalRepository
                    .findAllByExperimentIdAndExperimentVersionAndTenantId(
                            experiment.getId(), experiment.getExperimentVersion(), principal.tenantId())
                    .stream()
                    .filter(a -> a.isValidAt(now))
                    .count();
            if (validCount >= resolved.minApprovers) {
                experiment.transitionTo(ExperimentLifecycleState.APPROVED);
                experimentRepository.save(experiment);
            }
        }

        recordAudit(experiment, "APPROVAL_" + decision, verifiedApprover,
                fromState.name(), experiment.getLifecycleState().name(),
                "Approval decision=" + decision + " by " + verifiedApprover, Map.of());

        return toApprovalResponse(approval);
    }

    @Transactional
    public ApprovalResponse revokeApproval(
            HumanPrincipal principal,
            UUID topologyId,
            UUID experimentId,
            UUID approvalId,
            RevokeApprovalRequest request
    ) {
        requirePermission(principal, "experiment.revoke_approval");
        ChaosExperiment experiment = requireTenantExperiment(principal, topologyId, experimentId);
        ExperimentApproval approval = approvalRepository
                .findByIdAndExperimentIdAndTenantId(approvalId, experimentId, principal.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException("Approval not found: " + approvalId));

        Instant now = Instant.now(clock);
        String revoker = actorIdentity(principal);
        approval.revoke(revoker, request.reason().trim(), now);
        approvalRepository.save(approval);

        ExperimentLifecycleState fromState = experiment.getLifecycleState();
        if (fromState == ExperimentLifecycleState.APPROVED
                || fromState == ExperimentLifecycleState.READY_FOR_EXECUTION) {
            experiment.transitionTo(ExperimentLifecycleState.AWAITING_APPROVAL);
            experimentRepository.save(experiment);
        }

        recordAudit(experiment, "APPROVAL_REVOKED", revoker,
                fromState.name(), experiment.getLifecycleState().name(),
                "Approval revoked: " + request.reason(), Map.of());
        return toApprovalResponse(approval);
    }

    @Transactional
    public ExecutionContractResponse authorizeExecutionContract(
            HumanPrincipal principal,
            UUID topologyId,
            UUID experimentId
    ) {
        requirePermission(principal, "experiment.approve");
        ChaosExperiment experiment = requireTenantExperiment(principal, topologyId, experimentId);
        if (experiment.getLifecycleState() != ExperimentLifecycleState.APPROVED) {
            throw new IllegalStateException(
                    "Execution authorization requires APPROVED state, was " + experiment.getLifecycleState());
        }

        ResolvedPolicy resolved = resolveEffectivePolicy(
                principal.tenantId(), experiment.getEnvironment().getId(), new ArrayList<>());
        if (resolved.policy == null) {
            throw new IllegalStateException("No safety policy configured (default-deny)");
        }

        Instant now = Instant.now(clock);
        List<ExperimentApproval> validApprovals = approvalRepository
                .findAllByExperimentIdAndExperimentVersionAndTenantId(
                        experiment.getId(), experiment.getExperimentVersion(), principal.tenantId())
                .stream()
                .filter(a -> a.isValidAt(now))
                .toList();
        if (validApprovals.size() < resolved.minApprovers) {
            throw new IllegalStateException(
                    "Insufficient valid approvals (" + validApprovals.size() + " < " + resolved.minApprovers + ")");
        }

        TopologySnapshot snapshot = snapshotRepository
                .findByIdAndTopologyIdAndTenantId(experiment.getSnapshotId(), topologyId, principal.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException("Snapshot not found"));

        String nonce = UUID.randomUUID().toString().replace("-", "");
        Instant expiresAt = now.plus(Duration.ofMinutes(30));
        List<UUID> approvalIds = validApprovals.stream().map(ExperimentApproval::getId).toList();
        String digest = computeContractDigest(experiment, resolved.policy, snapshot, approvalIds, nonce);

        ExperimentExecutionContract contract = contractRepository.save(new ExperimentExecutionContract(
                UUID.randomUUID(),
                experiment,
                approvalIds,
                resolved.policy.getId(),
                resolved.policy.getPolicyVersion(),
                snapshot.getVersionNumber(),
                now,
                expiresAt,
                nonce,
                digest
        ));

        ExperimentLifecycleState fromState = experiment.getLifecycleState();
        experiment.transitionTo(ExperimentLifecycleState.READY_FOR_EXECUTION);
        experimentRepository.save(experiment);

        recordAudit(experiment, "EXECUTION_CONTRACT_ISSUED", actorIdentity(principal),
                fromState.name(), experiment.getLifecycleState().name(),
                "Issued immutable GOVERNANCE_ONLY execution contract " + contract.getId(), Map.of());

        return toContractResponse(contract);
    }

    @Transactional
    public ExperimentResponse updateParametersAndInvalidateApprovals(
            HumanPrincipal principal,
            UUID topologyId,
            UUID experimentId,
            Map<String, String> newParameters,
            int newDurationSeconds,
            int newBlastRadiusLimit
    ) {
        requirePermission(principal, "experiment.create");
        ChaosExperiment experiment = requireTenantExperiment(principal, topologyId, experimentId);
        ExperimentLifecycleState fromState = experiment.getLifecycleState();
        Map<String, String> validated = ScenarioParameterValidator.validateAndNormalize(
                experiment.getFailureType(), experiment.getTargetNode().getId(), newParameters);

        experiment.bumpVersionForMaterialChange(validated, newDurationSeconds, newBlastRadiusLimit);
        experimentRepository.save(experiment);
        versionRepository.save(new ExperimentVersion(UUID.randomUUID(), experiment, Instant.now(clock)));

        recordAudit(experiment, "EXPERIMENT_VERSION_BUMPED", actorIdentity(principal),
                fromState.name(), experiment.getLifecycleState().name(),
                "Material update bumped experimentVersion to " + experiment.getExperimentVersion()
                        + " and invalidated prior approvals", Map.of());
        return toExperimentResponse(experiment);
    }

    @Transactional
    public ExperimentResponse cancelExperiment(
            HumanPrincipal principal,
            UUID topologyId,
            UUID experimentId
    ) {
        requirePermission(principal, "experiment.create");
        ChaosExperiment experiment = requireTenantExperiment(principal, topologyId, experimentId);
        ExperimentLifecycleState fromState = experiment.getLifecycleState();
        experiment.transitionTo(ExperimentLifecycleState.CANCELLED);
        experimentRepository.save(experiment);
        recordAudit(experiment, "EXPERIMENT_CANCELLED", actorIdentity(principal),
                fromState.name(), ExperimentLifecycleState.CANCELLED.name(),
                "Proposal cancelled", Map.of());
        return toExperimentResponse(experiment);
    }

    @Transactional(readOnly = true)
    public List<AuditEventResponse> getAuditHistory(
            HumanPrincipal principal,
            UUID topologyId,
            UUID experimentId
    ) {
        requirePermission(principal, "audit.read");
        requireTenantExperiment(principal, topologyId, experimentId);
        return auditRepository.findAllByExperimentIdAndTenantIdOrderByCreatedAtAsc(experimentId, principal.tenantId())
                .stream()
                .map(e -> new AuditEventResponse(
                        e.getId(), e.getExperimentVersion(), e.getEventType(),
                        e.getActorIdentity(), e.getFromState(), e.getToState(),
                        e.getSummary(), e.getCreatedAt()))
                .toList();
    }

    private static void requirePermission(HumanPrincipal principal, String permission) {
        if (principal == null || !principal.hasPermission(permission)) {
            throw new AccessDeniedException("Missing required permission: " + permission);
        }
    }

    private static String actorIdentity(HumanPrincipal principal) {
        return "user:" + principal.userId();
    }

    private ResolvedPolicy resolveEffectivePolicy(UUID tenantId, UUID environmentId, List<String> warnings) {
        Optional<ExperimentSafetyPolicy> tenantOpt = policyRepository.findByTenantIdAndEnvironmentIsNull(tenantId)
                .filter(ExperimentSafetyPolicy::isEnabled);
        Optional<ExperimentSafetyPolicy> envOpt = policyRepository
                .findByTenantIdAndEnvironmentId(tenantId, environmentId)
                .filter(ExperimentSafetyPolicy::isEnabled);

        if (tenantOpt.isEmpty() && envOpt.isEmpty()) {
            return new ResolvedPolicy(null, true, List.of(), List.of(), List.of(), List.of(), List.of(),
                    0, 0, BigDecimal.ZERO, 1, false, true, false, true);
        }
        if (envOpt.isPresent() && tenantOpt.isEmpty()) {
            return fromSingle(envOpt.get());
        }
        if (tenantOpt.isPresent() && envOpt.isEmpty()) {
            return fromSingle(tenantOpt.get());
        }

        ExperimentSafetyPolicy t = tenantOpt.get();
        ExperimentSafetyPolicy e = envOpt.get();
        if (t.isProhibitProduction() != e.isProhibitProduction()
                || t.getMaxDurationSeconds() != e.getMaxDurationSeconds()
                || t.getMinApprovers() != e.getMinApprovers()) {
            warnings.add("Tenant-level and environment-level policies differ; strictest limits applied");
        }
        return new ResolvedPolicy(
                e,
                t.isProhibitProduction() || e.isProhibitProduction(),
                e.getAllowedEnvironmentTypes().isEmpty() ? t.getAllowedEnvironmentTypes() : e.getAllowedEnvironmentTypes(),
                e.getAllowedFailureTypes().isEmpty() ? t.getAllowedFailureTypes() : e.getAllowedFailureTypes(),
                e.getAllowedComponentTypes().isEmpty() ? t.getAllowedComponentTypes() : e.getAllowedComponentTypes(),
                e.getRestrictedComponentTypes().isEmpty() ? t.getRestrictedComponentTypes() : e.getRestrictedComponentTypes(),
                e.getExcludedResourceIds().isEmpty() ? t.getExcludedResourceIds() : e.getExcludedResourceIds(),
                Math.min(t.getMaxDurationSeconds(), e.getMaxDurationSeconds()),
                Math.min(t.getMaxAffectedResources(), e.getMaxAffectedResources()),
                t.getMaxBlastRadiusScore().min(e.getMaxBlastRadiusScore()),
                Math.max(t.getMinApprovers(), e.getMinApprovers()),
                t.isAllowSelfApproval() && e.isAllowSelfApproval(),
                t.isRequireRecoveryPlan() || e.isRequireRecoveryPlan(),
                t.isRequireMaintenanceWindow() || e.isRequireMaintenanceWindow(),
                t.isBlockStaleTopology() || e.isBlockStaleTopology()
        );
    }

    private static ResolvedPolicy fromSingle(ExperimentSafetyPolicy p) {
        return new ResolvedPolicy(
                p, p.isProhibitProduction(), p.getAllowedEnvironmentTypes(),
                p.getAllowedFailureTypes(), p.getAllowedComponentTypes(),
                p.getRestrictedComponentTypes(), p.getExcludedResourceIds(),
                p.getMaxDurationSeconds(), p.getMaxAffectedResources(),
                p.getMaxBlastRadiusScore(), p.getMinApprovers(),
                p.isAllowSelfApproval(), p.isRequireRecoveryPlan(),
                p.isRequireMaintenanceWindow(), p.isBlockStaleTopology()
        );
    }

    private Topology requireTenantTopology(HumanPrincipal principal, UUID topologyId) {
        return topologyRepository.findByIdAndTenantId(topologyId, principal.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException("Topology not found: " + topologyId));
    }

    private ChaosExperiment requireTenantExperiment(
            HumanPrincipal principal, UUID topologyId, UUID experimentId
    ) {
        requireTenantTopology(principal, topologyId);
        return experimentRepository.findByIdAndTopologyIdAndTenantId(experimentId, topologyId, principal.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException("Experiment not found: " + experimentId));
    }

    private void recordAudit(
            ChaosExperiment exp, String eventType, String actor,
            String fromState, String toState, String summary, Map<String, String> details
    ) {
        auditRepository.save(new ExperimentAuditEvent(
                UUID.randomUUID(),
                exp.getTenant().getId(),
                exp.getId(),
                exp.getExperimentVersion(),
                eventType,
                actor,
                fromState,
                toState,
                summary,
                details,
                Instant.now(clock)
        ));
    }

    private static String computeContractDigest(
            ChaosExperiment exp, ExperimentSafetyPolicy policy,
            TopologySnapshot snap, List<UUID> approvalIds, String nonce
    ) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            String payload = exp.getId() + "|" + exp.getExperimentVersion() + "|"
                    + policy.getId() + ":" + policy.getPolicyVersion() + "|"
                    + snap.getId() + ":" + snap.getVersionNumber() + "|"
                    + approvalIds + "|" + nonce;
            return HexFormat.of().formatHex(md.digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static SafetyPolicyResponse toPolicyResponse(ExperimentSafetyPolicy p) {
        return new SafetyPolicyResponse(
                p.getId(), p.getTenant().getId(),
                p.getEnvironment() != null ? p.getEnvironment().getId() : null,
                p.getPolicyVersion(), p.isEnabled(), p.isProhibitProduction(),
                p.getMaxDurationSeconds(), p.getMaxAffectedResources(),
                p.getMaxBlastRadiusScore(), p.getMinApprovers(),
                p.isAllowSelfApproval(), p.isRequireRecoveryPlan(),
                p.isRequireMaintenanceWindow(), p.isBlockStaleTopology());
    }

    private static ExperimentResponse toExperimentResponse(ChaosExperiment e) {
        return new ExperimentResponse(
                e.getId(), e.getTenant().getId(), e.getEnvironment().getId(),
                e.getTopology().getId(), e.getSnapshotId(), e.getTargetNode().getId(),
                e.getSimulationRunId(), e.getName(), e.getFailureType(),
                e.getRequestedDurationSeconds(), e.getRequestedBlastRadiusLimit(),
                e.getRiskClassification(), e.getRiskScore(), e.getCreatorIdentity(),
                e.getExperimentVersion(), e.getLifecycleState(), e.getAbortConditions(),
                e.getCreatedAt(), e.getUpdatedAt());
    }

    private static PolicyEvaluationResponse toEvaluationResponse(ExperimentPolicyEvaluation ev) {
        return new PolicyEvaluationResponse(
                ev.getId(), ev.getExperimentId(), ev.getExperimentVersion(),
                ev.getPolicyId(), ev.getPolicyVersion(), ev.getDecision(),
                ev.getRiskScore(), ev.getRiskClassification(),
                ev.getBlockingReasons(), ev.getWarnings(), ev.getRiskFactors(),
                ev.getEvaluatedAt());
    }

    private static ApprovalResponse toApprovalResponse(ExperimentApproval a) {
        return new ApprovalResponse(
                a.getId(), a.getExperimentId(), a.getExperimentVersion(),
                a.getApproverIdentity(), a.getDecision(), a.getComments(),
                a.getApprovalScope(), a.getExpiresAt(), a.isRevoked(), a.getDecidedAt());
    }

    private static ExecutionContractResponse toContractResponse(ExperimentExecutionContract c) {
        return new ExecutionContractResponse(
                c.getId(), c.getTenantId(), c.getEnvironmentId(),
                c.getExperimentId(), c.getExperimentVersion(), c.getTargetNodeId(),
                c.getFailureType(), c.getMaxDurationSeconds(), c.getMaxBlastRadius(),
                c.getApprovalIds(), c.getPolicyId(), c.getPolicyVersion(),
                c.getSnapshotId(), c.getSnapshotVersion(), c.getIssuedAt(),
                c.getExpiresAt(), c.getNonce(), c.getContractDigest(), c.getGovernanceMode());
    }

    private record ResolvedPolicy(
            ExperimentSafetyPolicy policy,
            boolean prohibitProduction,
            List<String> allowedEnvTypes,
            List<String> allowedFailureTypes,
            List<String> allowedComponentTypes,
            List<String> restrictedComponentTypes,
            List<String> excludedResourceIds,
            int maxDurationSeconds,
            int maxAffectedResources,
            BigDecimal maxBlastRadiusScore,
            int minApprovers,
            boolean allowSelfApproval,
            boolean requireRecoveryPlan,
            boolean requireMaintenanceWindow,
            boolean blockStaleTopology
    ) {
    }
}
