package io.phantom.controlplane.integrations.pcp.web;

import io.phantom.controlplane.integrations.pcp.security.ConnectorAuthenticationService;
import io.phantom.controlplane.integrations.pcp.security.ConnectorPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Outbound-only mTLS PCP v1 endpoints for receiving customer-side experiment lifecycle events
 * and sanitized execution results (M10.2).
 */
@RestController
@RequestMapping("/pcp/v1/experiments")
public class PcpExperimentController {

    private static final Logger log = LoggerFactory.getLogger(PcpExperimentController.class);

    private final ConnectorAuthenticationService authService;

    public PcpExperimentController(ConnectorAuthenticationService authService) {
        this.authService = authService;
    }

    @PostMapping(value = "/events", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ReportLifecycleResponse> reportLifecycleEvent(
            HttpServletRequest httpRequest,
            @Valid @RequestBody ReportLifecycleRequest request
    ) {
        ConnectorPrincipal principal = authService.authenticate(
                httpRequest,
                request.connectorId(),
                request.event().tenantId(),
                request.event().environmentId()
        );
        if (!Objects.equals(principal.tenantId(), request.event().tenantId())
                || !Objects.equals(principal.environmentId(), request.event().environmentId())) {
            throw new IllegalArgumentException("Event tenant/environment does not match mTLS connector binding");
        }
        log.info("PCP experiment lifecycle event executionId={} state={} eventType={} outcome={}",
                request.event().executionId(),
                request.event().toState(),
                request.event().eventType(),
                request.event().outcome());
        return ResponseEntity.ok(new ReportLifecycleResponse(true, request.event().eventId()));
    }

    @PostMapping(value = "/results", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ReportResultResponse> reportSanitizedResult(
            HttpServletRequest httpRequest,
            @Valid @RequestBody ReportResultRequest request
    ) {
        ConnectorPrincipal principal = authService.authenticate(
                httpRequest,
                request.connectorId(),
                request.result().tenantId(),
                request.result().environmentId()
        );
        if (!Objects.equals(principal.tenantId(), request.result().tenantId())
                || !Objects.equals(principal.environmentId(), request.result().environmentId())) {
            throw new IllegalArgumentException("Result tenant/environment does not match mTLS connector binding");
        }
        log.info("PCP experiment sanitized result executionId={} profile={} finalState={} cleanup={}",
                request.result().executionId(),
                request.result().executionProfile(),
                request.result().finalState(),
                request.result().cleanupOutcome());
        return ResponseEntity.ok(new ReportResultResponse(true, request.result().executionId()));
    }

    @ExceptionHandler(ConnectorAuthenticationService.ConnectorAuthException.class)
    public ResponseEntity<PcpServerContracts.ErrorResponse> handleAuthError(
            ConnectorAuthenticationService.ConnectorAuthException ex
    ) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new PcpServerContracts.ErrorResponse(
                PcpServerContracts.VERSION, "UNAUTHORIZED", ex.getMessage(), null, null, Instant.now(), false));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<PcpServerContracts.ErrorResponse> handleBadRequest(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(new PcpServerContracts.ErrorResponse(
                PcpServerContracts.VERSION, "BAD_REQUEST", ex.getMessage(), null, null, Instant.now(), false));
    }

    public record LifecycleEventPayload(
            @NotNull UUID eventId,
            @NotNull UUID executionId,
            @NotNull UUID contractId,
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotNull UUID experimentId,
            long experimentVersion,
            long fencingToken,
            int attemptNumber,
            String fromState,
            String toState,
            String eventType,
            String outcome,
            String summary,
            Instant occurredAt
    ) {
    }

    public record ReportLifecycleRequest(
            @NotNull UUID connectorId,
            @Valid @NotNull LifecycleEventPayload event
    ) {
    }

    public record ReportLifecycleResponse(boolean accepted, UUID eventId) {
    }

    public record SanitizedResultPayload(
            @NotNull UUID executionId,
            @NotNull UUID contractId,
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotNull UUID experimentId,
            long experimentVersion,
            String executionProfile,
            String scenarioType,
            String finalState,
            String policyDecision,
            String cleanupOutcome,
            long cpuUsedMillicores,
            long memoryUsedMb,
            long durationMillis,
            List<String> validationChecks,
            List<String> approvedErrorCodes,
            Instant startedAt,
            Instant completedAt
    ) {
    }

    public record ReportResultRequest(
            @NotNull UUID connectorId,
            @Valid @NotNull SanitizedResultPayload result
    ) {
    }

    public record ReportResultResponse(boolean accepted, UUID executionId) {
    }
}
