package io.phantom.controlplane.domain.governance;

import io.phantom.controlplane.domain.DomainProvisioningService;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.ApprovalDecisionRequest;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.CreateExperimentRequest;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.ExecutionContractResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.ExperimentResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.PolicyEvaluationResponse;
import io.phantom.controlplane.domain.governance.ChaosGovernanceContracts.UpsertSafetyPolicyRequest;
import io.phantom.controlplane.domain.identity.HumanPrincipal;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.topology.ComponentLifecycleState;
import io.phantom.controlplane.domain.topology.ComponentType;
import io.phantom.controlplane.domain.topology.CriticalityLevel;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateSnapshotRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateTopologyRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.RegisterNodeRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.SnapshotResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyNodeResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinService;
import io.phantom.controlplane.domain.topology.InfrastructureProvider;
import io.phantom.controlplane.domain.topology.RelationshipProvenance;
import io.phantom.controlplane.domain.topology.ScenarioFailureType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class ChaosGovernancePostgresIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired private DomainProvisioningService provisioningService;
    @Autowired private DigitalTwinService digitalTwinService;
    @Autowired private ChaosGovernanceService governanceService;
    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    void enforcesGovernanceWorkflowAndImmutableAuditEventsInPostgres() {
        Tenant tenant = provisioningService.createTenant("Gov Corp", "gov-corp");
        Project project = provisioningService.createProject(tenant.getId(), "Core", "core", null);
        ExecutionEnvironment env = provisioningService.createExecutionEnvironment(
                tenant.getId(), project.getId(), "staging", EnvironmentType.STAGING);
        AuthorizedTenantContext auth = new AuthorizedTenantContext(tenant.getId(), env.getId(), UUID.randomUUID());
        Set<String> allPerms = Set.of(
                "policy.read", "policy.manage",
                "experiment.create", "experiment.read", "experiment.evaluate",
                "experiment.approve", "experiment.reject", "experiment.revoke_approval",
                "experiment.authorize_execution", "audit.read");
        HumanPrincipal creator = new HumanPrincipal(
                UUID.randomUUID(), "https://idp.example", "sub-creator", "Creator", tenant.getId(), allPerms);
        HumanPrincipal approver = new HumanPrincipal(
                UUID.randomUUID(), "https://idp.example", "sub-approver", "Approver", tenant.getId(), allPerms);

        TopologyResponse topology = digitalTwinService.createTopology(
                auth, project.getId(), new CreateTopologyRequest(env.getId(), "staging-graph", null, null));
        TopologyNodeResponse pod = digitalTwinService.registerComponent(auth, topology.id(), new RegisterNodeRequest(
                "k8s://pod-1", "checkout-pod", ComponentType.CONTAINER, InfrastructureProvider.KUBERNETES,
                "us-east-1", null, ComponentLifecycleState.ACTIVE, CriticalityLevel.MEDIUM, Map.of(), Map.of()));
        SnapshotResponse snap = digitalTwinService.createSnapshot(
                auth, topology.id(), new CreateSnapshotRequest(RelationshipProvenance.OBSERVED, Map.of()));

        governanceService.upsertPolicy(creator, env.getId(), new UpsertSafetyPolicyRequest(
                true, true, List.of("STAGING"), List.of("POD_FAILURE"), List.of("CONTAINER"),
                List.of(), List.of(), 120, 10, new BigDecimal("60.00"), 1, false, true, false, true));

        ExperimentResponse exp = governanceService.createExperiment(creator, topology.id(), new CreateExperimentRequest(
                "pod-fail", null, snap.id(), pod.id(), null, ScenarioFailureType.POD_FAILURE,
                Map.of(), 60, 5, null, null, Map.of("strategy", "restart"), List.of()));

        PolicyEvaluationResponse eval = governanceService.evaluatePolicyAndRisk(creator, topology.id(), exp.id());
        assertThat(eval.decision()).isEqualTo("ALLOW");

        governanceService.requestApproval(creator, topology.id(), exp.id());
        governanceService.decideApproval(approver, topology.id(), exp.id(), new ApprovalDecisionRequest(
                "APPROVED", "ok", "SINGLE", Instant.now().plusSeconds(3600)));

        ExecutionContractResponse contract = governanceService.authorizeExecutionContract(
                creator, topology.id(), exp.id());
        assertThat(contract.governanceMode()).isEqualTo("GOVERNANCE_ONLY");

        // V10 trigger blocks UPDATE or DELETE on experiment_audit_events
        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE experiment_audit_events SET summary = 'tampered' WHERE experiment_id = ?", exp.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbcTemplate.update(
                "DELETE FROM experiment_audit_events WHERE experiment_id = ?", exp.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
