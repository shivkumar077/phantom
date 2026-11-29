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
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.DigitalTwinAuthException;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ApiErrorResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinController;
import io.phantom.controlplane.domain.topology.TopologyConflictException;
import io.phantom.controlplane.domain.topology.TopologyNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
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
 * Tenant- and environment-authorized REST API for Chaos Experiment Governance & Safety (M9.2).
 * Does not expose any endpoint that executes live chaos against infrastructure.
 */
@RestController
@RequestMapping("/api/v1")
public class ChaosGovernanceController {

    private final DigitalTwinAuthorizationService authorizationService;
    private final ChaosGovernanceService governanceService;

    public ChaosGovernanceController(
            DigitalTwinAuthorizationService authorizationService,
            ChaosGovernanceService governanceService
    ) {
        this.authorizationService = authorizationService;
        this.governanceService = governanceService;
    }

    @PutMapping(
            value = "/safety-policy",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<SafetyPolicyResponse> upsertTenantPolicy(
            HttpServletRequest httpRequest,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @Valid @RequestBody UpsertSafetyPolicyRequest request
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(httpRequest, tenantId);
        return ResponseEntity.ok(governanceService.upsertPolicy(auth, null, request));
    }

    @PutMapping(
            value = "/environments/{environmentId}/safety-policy",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<SafetyPolicyResponse> upsertEnvironmentPolicy(
            HttpServletRequest httpRequest,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("environmentId") UUID environmentId,
            @Valid @RequestBody UpsertSafetyPolicyRequest request
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(httpRequest, tenantId);
        return ResponseEntity.ok(governanceService.upsertPolicy(auth, environmentId, request));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/experiments",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ExperimentResponse> createExperiment(
            HttpServletRequest httpRequest,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @Valid @RequestBody CreateExperimentRequest request
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(httpRequest, tenantId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(governanceService.createExperiment(auth, topologyId, request));
    }

    @GetMapping(value = "/topologies/{topologyId}/experiments/{experimentId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ExperimentResponse> getExperiment(
            HttpServletRequest httpRequest,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(httpRequest, tenantId);
        return ResponseEntity.ok(governanceService.getExperiment(auth, topologyId, experimentId));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/experiments/{experimentId}/evaluate",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<PolicyEvaluationResponse> evaluateExperiment(
            HttpServletRequest httpRequest,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(httpRequest, tenantId);
        return ResponseEntity.ok(governanceService.evaluatePolicyAndRisk(auth, topologyId, experimentId));
    }

    @GetMapping(
            value = "/topologies/{topologyId}/experiments/{experimentId}/risk-assessment",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<PolicyEvaluationResponse> getRiskAssessment(
            HttpServletRequest httpRequest,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(httpRequest, tenantId);
        return ResponseEntity.ok(governanceService.getLatestRiskAssessment(auth, topologyId, experimentId));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/experiments/{experimentId}/request-approval",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ExperimentResponse> requestApproval(
            HttpServletRequest httpRequest,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(httpRequest, tenantId);
        return ResponseEntity.ok(governanceService.requestApproval(auth, topologyId, experimentId));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/experiments/{experimentId}/approvals",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ApprovalResponse> decideApproval(
            HttpServletRequest httpRequest,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId,
            @Valid @RequestBody ApprovalDecisionRequest request
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(httpRequest, tenantId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(governanceService.decideApproval(auth, topologyId, experimentId, request));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/experiments/{experimentId}/approvals/{approvalId}/revoke",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ApprovalResponse> revokeApproval(
            HttpServletRequest httpRequest,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId,
            @PathVariable("approvalId") UUID approvalId,
            @Valid @RequestBody RevokeApprovalRequest request
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(httpRequest, tenantId);
        return ResponseEntity.ok(governanceService.revokeApproval(auth, topologyId, experimentId, approvalId, request));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/experiments/{experimentId}/authorize",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ExecutionContractResponse> authorizeContract(
            HttpServletRequest httpRequest,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(httpRequest, tenantId);
        return ResponseEntity.ok(governanceService.authorizeExecutionContract(auth, topologyId, experimentId));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/experiments/{experimentId}/cancel",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ExperimentResponse> cancelExperiment(
            HttpServletRequest httpRequest,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(httpRequest, tenantId);
        return ResponseEntity.ok(governanceService.cancelExperiment(auth, topologyId, experimentId));
    }

    @GetMapping(
            value = "/topologies/{topologyId}/experiments/{experimentId}/audit",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<List<AuditEventResponse>> getAuditHistory(
            HttpServletRequest httpRequest,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("experimentId") UUID experimentId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(httpRequest, tenantId);
        return ResponseEntity.ok(governanceService.getAuditHistory(auth, topologyId, experimentId));
    }

    @ExceptionHandler(DigitalTwinAuthException.class)
    public ResponseEntity<ApiErrorResponse> handleUnauthorized(DigitalTwinAuthException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ApiErrorResponse("UNAUTHORIZED", ex.getMessage(), Instant.now()));
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<ApiErrorResponse> handleForbidden(SecurityException ex) {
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
            MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class
    })
    public ResponseEntity<ApiErrorResponse> handleBadRequest(Exception ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiErrorResponse("BAD_REQUEST", ex.getMessage(), Instant.now()));
    }
}
