package io.phantom.controlplane.integrations.pcp.web;

import io.phantom.controlplane.integrations.pcp.security.ConnectorAuthenticationService;
import io.phantom.controlplane.integrations.pcp.security.ConnectorPrincipal;
import io.phantom.controlplane.integrations.pcp.service.ConnectorEnrollmentService;
import io.phantom.controlplane.integrations.pcp.service.ConnectorHeartbeatService;
import io.phantom.controlplane.integrations.pcp.service.DiscoveryIngestionService;
import io.phantom.controlplane.integrations.pcp.service.JobDispatchService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

/**
 * Control-plane REST controller implementing all 9 PCP v1 operations.
 */
@RestController
@RequestMapping("/pcp/v1")
public class PcpController {

    private final ConnectorAuthenticationService authService;
    private final ConnectorEnrollmentService enrollmentService;
    private final ConnectorHeartbeatService heartbeatService;
    private final JobDispatchService dispatchService;
    private final DiscoveryIngestionService discoveryIngestionService;

    public PcpController(
            ConnectorAuthenticationService authService,
            ConnectorEnrollmentService enrollmentService,
            ConnectorHeartbeatService heartbeatService,
            JobDispatchService dispatchService,
            DiscoveryIngestionService discoveryIngestionService
    ) {
        this.authService = authService;
        this.enrollmentService = enrollmentService;
        this.heartbeatService = heartbeatService;
        this.dispatchService = dispatchService;
        this.discoveryIngestionService = discoveryIngestionService;
    }

    @PostMapping(value = "/enroll", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PcpServerContracts.EnrollResponse> enroll(
            @Valid @RequestBody PcpServerContracts.EnrollRequest request
    ) {
        return ResponseEntity.ok(enrollmentService.enroll(request));
    }

    @PostMapping(value = "/heartbeat", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PcpServerContracts.HeartbeatResponse> heartbeat(
            HttpServletRequest httpRequest,
            @Valid @RequestBody PcpServerContracts.HeartbeatRequest request
    ) {
        ConnectorPrincipal principal = authenticate(httpRequest, request.metadata());
        return ResponseEntity.ok(heartbeatService.recordHeartbeat(principal, request));
    }

    @PostMapping(value = "/jobs/poll", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PcpServerContracts.PollJobsResponse> pollJobs(
            HttpServletRequest httpRequest,
            @Valid @RequestBody PcpServerContracts.PollJobsRequest request
    ) {
        ConnectorPrincipal principal = authenticate(httpRequest, request.metadata());
        return ResponseEntity.ok(dispatchService.pollAndLease(principal, request));
    }

    @PostMapping(value = "/jobs/{id}/ack", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PcpServerContracts.AckJobResponse> acknowledgeJob(
            HttpServletRequest httpRequest,
            @PathVariable("id") UUID jobId,
            @Valid @RequestBody PcpServerContracts.AckJobRequest request
    ) {
        ConnectorPrincipal principal = authenticate(httpRequest, request.metadata());
        return ResponseEntity.ok(dispatchService.acknowledgeJob(principal, jobId, request));
    }

    @PostMapping(value = "/jobs/{id}/events", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PcpServerContracts.JobEventsResponse> reportEvents(
            HttpServletRequest httpRequest,
            @PathVariable("id") UUID jobId,
            @Valid @RequestBody PcpServerContracts.JobEventsRequest request
    ) {
        ConnectorPrincipal principal = authenticate(httpRequest, request.metadata());
        return ResponseEntity.ok(dispatchService.ingestEvents(principal, jobId, request));
    }

    @PostMapping(value = "/jobs/{id}/results", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PcpServerContracts.SubmitResultsResponse> submitResults(
            HttpServletRequest httpRequest,
            @PathVariable("id") UUID jobId,
            @Valid @RequestBody PcpServerContracts.SubmitResultsRequest request
    ) {
        ConnectorPrincipal principal = authenticate(httpRequest, request.metadata());
        return ResponseEntity.ok(dispatchService.submitResults(principal, jobId, request));
    }

    @PostMapping(value = "/jobs/{id}/complete", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PcpServerContracts.CompleteJobResponse> completeJob(
            HttpServletRequest httpRequest,
            @PathVariable("id") UUID jobId,
            @Valid @RequestBody PcpServerContracts.CompleteJobRequest request
    ) {
        ConnectorPrincipal principal = authenticate(httpRequest, request.metadata());
        return ResponseEntity.ok(dispatchService.completeJob(principal, jobId, request));
    }

    @PostMapping(value = "/telemetry/batch", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PcpServerContracts.TelemetryBatchResponse> telemetryBatch(
            HttpServletRequest httpRequest,
            @Valid @RequestBody PcpServerContracts.TelemetryBatchRequest request
    ) {
        ConnectorPrincipal principal = authenticate(httpRequest, request.metadata());
        return ResponseEntity.ok(heartbeatService.ingestTelemetry(principal, request));
    }

    @PostMapping(value = "/certificates/renew", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PcpServerContracts.RenewCertificateResponse> renewCertificate(
            HttpServletRequest httpRequest,
            @Valid @RequestBody PcpServerContracts.RenewCertificateRequest request
    ) {
        ConnectorPrincipal principal = authenticate(httpRequest, request.metadata());
        return ResponseEntity.ok(enrollmentService.renewCertificate(principal, request));
    }

    @PostMapping(value = "/jobs/{id}/checkout-token", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PcpServerContracts.CheckoutTokenResponse> issueCheckoutToken(
            HttpServletRequest httpRequest,
            @PathVariable("id") UUID jobId,
            @Valid @RequestBody PcpServerContracts.CheckoutTokenRequest request
    ) {
        ConnectorPrincipal principal = authenticate(httpRequest, request.metadata());
        return ResponseEntity.ok(dispatchService.issueCheckoutToken(principal, jobId, request));
    }

    @PostMapping(value = "/discovery/observations", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PcpServerContracts.IngestObservationsBatchResponse> ingestObservations(
            HttpServletRequest httpRequest,
            @Valid @RequestBody PcpServerContracts.IngestObservationsBatchRequest request
    ) {
        ConnectorPrincipal principal = authenticate(httpRequest, request.metadata());
        return ResponseEntity.ok(discoveryIngestionService.ingestBatch(principal, request));
    }

    private ConnectorPrincipal authenticate(
            HttpServletRequest request,
            PcpServerContracts.RequestMetadata meta
    ) {
        if (!PcpServerContracts.VERSION.equals(meta.protocolVersion())) {
            throw new IllegalArgumentException("Unsupported protocolVersion: " + meta.protocolVersion());
        }
        return authService.authenticate(
                request, meta.connectorId(), meta.tenantId(), meta.environmentId());
    }

    @ExceptionHandler(ConnectorAuthenticationService.ConnectorAuthException.class)
    public ResponseEntity<PcpServerContracts.ErrorResponse> handleAuthError(
            ConnectorAuthenticationService.ConnectorAuthException ex
    ) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new PcpServerContracts.ErrorResponse(
                PcpServerContracts.VERSION, "UNAUTHORIZED", ex.getMessage(), null, null, Instant.now(), false));
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<PcpServerContracts.ErrorResponse> handleForbidden(SecurityException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new PcpServerContracts.ErrorResponse(
                PcpServerContracts.VERSION, "FORBIDDEN", ex.getMessage(), null, null, Instant.now(), false));
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public ResponseEntity<PcpServerContracts.ErrorResponse> handleBadRequest(RuntimeException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new PcpServerContracts.ErrorResponse(
                PcpServerContracts.VERSION, "BAD_REQUEST", ex.getMessage(), null, null, Instant.now(), false));
    }
}
