package io.phantom.controlplane.domain.governance;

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
import io.phantom.controlplane.domain.identity.HumanIdentityService;
import io.phantom.controlplane.domain.identity.HumanPrincipal;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ApiErrorResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinController;
import io.phantom.controlplane.domain.topology.TopologyConflictException;
import io.phantom.controlplane.domain.topology.TopologyNotFoundException;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Human OIDC-authenticated, RBAC-authorized REST API for Chaos Experiment Governance (M9.2/M9.3).
 */
@RestController
@RequestMapping("/api/v1")
public class ChaosGovernanceController {

    private final HumanIdentityService identityService;
    private final ChaosGovernanceService governanceService;

    public ChaosGovernanceController(
            HumanIdentityService identityService,
            ChaosGovernanceService governanceService
    ) {
        this.identityService = identityService;
        this.governanceService = governanceService;
    }

    @PutMapping(
            value = "/safety-policy",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<SafetyPolicyResponse> upsertTenantPolicy(
            Authentication authentication,
            @RequestHeader(DigitalTwinController.TENANT_HEADER) UUID tenantId,
            @Valid @RequestBody UpsertSafetyPolicyRequest request
    ) {
        HumanPrincipal principal = identityService.authorizeTenantAction(
                authentication, tenantId, "policy.manage", "tenant:" + tenantId + ":safety-policy");
        return ResponseEntity.ok(governanceService.upsertPolicy(principal, null, request));
    }

    @PutMapping(
            value = "/environments/{environmentId}/safety-policy",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<SafetyPolicyResponse> upsertEnvironmentPolicy(
            Authentication authentication,
            @RequestHeader(DigitalTwinController.TENANT_HEADER) UUID tenantId,
            @PathVariable("environmentId") UUID environmentId,
            @Valid @RequestBody UpsertSafetyPolicyRequest request
    ) {
        HumanPrincipal principal = identityService.authorizeTenantAction(
                authentication, tenantId, "policy.manage", "environment:" + environmentId + ":safety-policy");
        return ResponseEntity.ok(governanceService.upsertPolicy(principal, environmentId, request));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/experiments",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ExperimentResponse> createExperiment(
            Authentication authentication,
            @RequestHeader(DigitalTwinController.TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @Valid @RequestBody CreateExperimentRequest request
    ) {
        HumanPrincipal principal = identityService.authorizeTenantAction(
                authentication, tenantId, "experiment.create", "topology:" + topologyId + ":experiments");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(governanceService.createExperiment(principal, topologyId, request));
    }

    @GetMapping(value = "/topologies/{topologyId}/experiments", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<ExperimentResponse>> listExperiments(
            Authentication authentication,
            @RequestHeader(DigitalTwinController.TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId
    ) {
        HumanPrincipal principal = identityService.authorizeTenantAction(
                authentication, tenantId, "experiment.read", "topology:" + topologyId + ":experiments");
        return ResponseEntity.ok(governanceService.listExperiments(principal, topologyId));
    }

    @GetMapping(value = "/topologies/{topologyId}/experiments/{experimentId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ExperimentResponse> getExperiment(
            Authentication authentication,
            @RequestHeader(DigitalTwinController.TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId
    ) {
        HumanPrincipal principal = identityService.authorizeTenantAction(
                authentication, tenantId, "experiment.read", "experiment:" + experimentId);
        return ResponseEntity.ok(governanceService.getExperiment(principal, topologyId, experimentId));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/experiments/{experimentId}/evaluate",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<PolicyEvaluationResponse> evaluateExperiment(
            Authentication authentication,
            @RequestHeader(DigitalTwinController.TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId
    ) {
        HumanPrincipal principal = identityService.authorizeTenantAction(
                authentication, tenantId, "experiment.create", "experiment:" + experimentId + ":evaluate");
        return ResponseEntity.ok(governanceService.evaluatePolicyAndRisk(principal, topologyId, experimentId));
    }

    @GetMapping(
            value = "/topologies/{topologyId}/experiments/{experimentId}/risk-assessment",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<PolicyEvaluationResponse> getRiskAssessment(
            Authentication authentication,
            @RequestHeader(DigitalTwinController.TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId
    ) {
        HumanPrincipal principal = identityService.authorizeTenantAction(
                authentication, tenantId, "experiment.read", "experiment:" + experimentId + ":risk");
        return ResponseEntity.ok(governanceService.getLatestRiskAssessment(principal, topologyId, experimentId));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/experiments/{experimentId}/request-approval",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ExperimentResponse> requestApproval(
            Authentication authentication,
            @RequestHeader(DigitalTwinController.TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId
    ) {
        HumanPrincipal principal = identityService.authorizeTenantAction(
                authentication, tenantId, "experiment.create", "experiment:" + experimentId + ":request-approval");
        return ResponseEntity.ok(governanceService.requestApproval(principal, topologyId, experimentId));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/experiments/{experimentId}/approvals",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ApprovalResponse> decideApproval(
            Authentication authentication,
            @RequestHeader(DigitalTwinController.TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId,
            @Valid @RequestBody ApprovalDecisionRequest request
    ) {
        String perm = "REJECTED".equalsIgnoreCase(request.decision().trim())
                ? "experiment.reject"
                : "experiment.approve";
        HumanPrincipal principal = identityService.authorizeTenantAction(
                authentication, tenantId, perm, "experiment:" + experimentId + ":approval");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(governanceService.decideApproval(principal, topologyId, experimentId, request));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/experiments/{experimentId}/approvals/{approvalId}/revoke",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ApprovalResponse> revokeApproval(
            Authentication authentication,
            @RequestHeader(DigitalTwinController.TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId,
            @PathVariable("approvalId") UUID approvalId,
            @Valid @RequestBody RevokeApprovalRequest request
    ) {
        HumanPrincipal principal = identityService.authorizeTenantAction(
                authentication, tenantId, "experiment.revoke_approval", "approval:" + approvalId);
        return ResponseEntity.ok(governanceService.revokeApproval(principal, topologyId, experimentId, approvalId, request));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/experiments/{experimentId}/authorize",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ExecutionContractResponse> authorizeContract(
            Authentication authentication,
            @RequestHeader(DigitalTwinController.TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId
    ) {
        HumanPrincipal principal = identityService.authorizeTenantAction(
                authentication, tenantId, "experiment.approve", "experiment:" + experimentId + ":authorize");
        return ResponseEntity.ok(governanceService.authorizeExecutionContract(principal, topologyId, experimentId));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/experiments/{experimentId}/cancel",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ExperimentResponse> cancelExperiment(
            Authentication authentication,
            @RequestHeader(DigitalTwinController.TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId
    ) {
        HumanPrincipal principal = identityService.authorizeTenantAction(
                authentication, tenantId, "experiment.create", "experiment:" + experimentId + ":cancel");
        return ResponseEntity.ok(governanceService.cancelExperiment(principal, topologyId, experimentId));
    }

    @GetMapping(
            value = "/topologies/{topologyId}/experiments/{experimentId}/audit",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<List<AuditEventResponse>> getAuditHistory(
            Authentication authentication,
            @RequestHeader(DigitalTwinController.TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId
    ) {
        HumanPrincipal principal = identityService.authorizeTenantAction(
                authentication, tenantId, "audit.read", "experiment:" + experimentId + ":audit");
        return ResponseEntity.ok(governanceService.getAuditHistory(principal, topologyId, experimentId));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiErrorResponse> handleUnauthorized(AuthenticationException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ApiErrorResponse("UNAUTHORIZED", ex.getMessage(), Instant.now()));
    }

    @ExceptionHandler({AccessDeniedException.class, SecurityException.class})
    public ResponseEntity<ApiErrorResponse> handleForbidden(RuntimeException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ApiErrorResponse("FORBIDDEN", ex.getMessage(), Instant.now()));
    }

    @ExceptionHandler(TopologyNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound(TopologyNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ApiErrorResponse("NOT_FOUND", ex.getMessage(), Instant.now()));
    }

    @ExceptionHandler(TopologyConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleConflict(TopologyConflictException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiErrorResponse("CONFLICT", ex.getMessage(), Instant.now()));
    }

    @ExceptionHandler({
            IllegalArgumentException.class,
            IllegalStateException.class,
            MethodArgumentNotValidException.class,
            MissingRequestHeaderException.class,
            MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class
    })
    public ResponseEntity<ApiErrorResponse> handleBadRequest(Exception ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiErrorResponse("BAD_REQUEST", ex.getMessage(), Instant.now()));
    }
}
