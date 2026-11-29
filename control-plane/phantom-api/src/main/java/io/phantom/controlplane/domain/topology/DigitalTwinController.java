package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.DigitalTwinAuthException;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ApiErrorResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateEdgeRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateSnapshotRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateTopologyRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ObservationResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ReconcileTopologyRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ReconciliationRunResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.RecordObservationRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.RegisterNodeRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.SnapshotResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyEdgeResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyNodeResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.UpdateNodeRequest;
import jakarta.servlet.http.HttpServletRequest;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Authenticated, tenant-authorized REST API for PHANTOM Digital Twin topologies,
 * components, relationships, observations, and immutable snapshots.
 */
@RestController
@RequestMapping("/api/v1")
public class DigitalTwinController {

    public static final String TENANT_HEADER = "X-Phantom-Tenant-Id";

    private final DigitalTwinAuthorizationService authorizationService;
    private final DigitalTwinService digitalTwinService;
    private final TopologyReconciliationService reconciliationService;

    public DigitalTwinController(
            DigitalTwinAuthorizationService authorizationService,
            DigitalTwinService digitalTwinService,
            TopologyReconciliationService reconciliationService
    ) {
        this.authorizationService = authorizationService;
        this.digitalTwinService = digitalTwinService;
        this.reconciliationService = reconciliationService;
    }

    @PostMapping(
            value = "/projects/{projectId}/topologies",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<TopologyResponse> createTopology(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("projectId") UUID projectId,
            @Valid @RequestBody CreateTopologyRequest request
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.manage", "project:" + projectId + ":topologies");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(digitalTwinService.createTopology(auth, projectId, request));
    }

    @GetMapping(value = "/projects/{projectId}/topologies", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<TopologyResponse>> listProjectTopologies(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("projectId") UUID projectId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.read", "project:" + projectId + ":topologies");
        return ResponseEntity.ok(digitalTwinService.listProjectTopologies(auth, projectId));
    }

    @GetMapping(value = "/topologies/{topologyId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TopologyResponse> getTopology(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.read", "topology:" + topologyId);
        return ResponseEntity.ok(digitalTwinService.getTopology(auth, topologyId));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/nodes",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<TopologyNodeResponse> registerNode(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @Valid @RequestBody RegisterNodeRequest request
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.manage", "topology:" + topologyId + ":nodes");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(digitalTwinService.registerComponent(auth, topologyId, request));
    }

    @GetMapping(value = "/topologies/{topologyId}/nodes", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<TopologyNodeResponse>> listNodes(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.read", "topology:" + topologyId + ":nodes");
        return ResponseEntity.ok(digitalTwinService.listComponents(auth, topologyId));
    }

    @PatchMapping(
            value = "/topologies/{topologyId}/nodes/{nodeId}",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<TopologyNodeResponse> updateNode(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("nodeId") UUID nodeId,
            @Valid @RequestBody UpdateNodeRequest request
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.manage", "node:" + nodeId);
        return ResponseEntity.ok(digitalTwinService.updateComponent(auth, topologyId, nodeId, request));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/edges",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<TopologyEdgeResponse> createEdge(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @Valid @RequestBody CreateEdgeRequest request
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.manage", "topology:" + topologyId + ":edges");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(digitalTwinService.createRelationship(auth, topologyId, request));
    }

    @GetMapping(value = "/topologies/{topologyId}/edges", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<TopologyEdgeResponse>> listEdges(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.read", "topology:" + topologyId + ":edges");
        return ResponseEntity.ok(digitalTwinService.listRelationships(auth, topologyId));
    }

    @DeleteMapping(value = "/topologies/{topologyId}/edges/{edgeId}")
    public ResponseEntity<Void> removeEdge(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("edgeId") UUID edgeId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.manage", "edge:" + edgeId);
        digitalTwinService.removeRelationship(auth, topologyId, edgeId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(
            value = "/topologies/{topologyId}/observations",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ObservationResponse> recordObservation(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @Valid @RequestBody RecordObservationRequest request
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.manage", "topology:" + topologyId + ":observations");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(digitalTwinService.recordObservation(auth, topologyId, request));
    }

    @GetMapping(value = "/topologies/{topologyId}/observations", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<ObservationResponse>> listObservations(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.read", "topology:" + topologyId + ":observations");
        return ResponseEntity.ok(digitalTwinService.listObservations(auth, topologyId));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/snapshots",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<SnapshotResponse> createSnapshot(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @Valid @RequestBody(required = false) CreateSnapshotRequest request
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.manage", "topology:" + topologyId + ":snapshots");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(digitalTwinService.createSnapshot(auth, topologyId, request));
    }

    @GetMapping(value = "/topologies/{topologyId}/snapshots", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<SnapshotResponse>> listSnapshots(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.read", "topology:" + topologyId + ":snapshots");
        return ResponseEntity.ok(digitalTwinService.listSnapshots(auth, topologyId));
    }

    @GetMapping(value = "/topologies/{topologyId}/snapshots/{snapshotId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<SnapshotResponse> getSnapshot(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("snapshotId") UUID snapshotId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.read", "snapshot:" + snapshotId);
        return ResponseEntity.ok(digitalTwinService.getSnapshot(auth, topologyId, snapshotId));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/reconciliations",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ReconciliationRunResponse> reconcileTopology(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @Valid @RequestBody ReconcileTopologyRequest request
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.manage", "topology:" + topologyId + ":reconcile");
        return ResponseEntity.ok(reconciliationService.reconcileBatch(auth, topologyId, request));
    }

    @GetMapping(value = "/topologies/{topologyId}/reconciliations", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<ReconciliationRunResponse>> listReconciliations(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.read", "topology:" + topologyId + ":reconciliations");
        return ResponseEntity.ok(reconciliationService.listRuns(auth, topologyId));
    }

    @GetMapping(value = "/topologies/{topologyId}/reconciliations/{runId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ReconciliationRunResponse> getReconciliationRun(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("runId") UUID runId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.read", "reconciliation:" + runId);
        return ResponseEntity.ok(reconciliationService.getRun(auth, topologyId, runId));
    }

    @ExceptionHandler({DigitalTwinAuthException.class, AuthenticationException.class})
    public ResponseEntity<ApiErrorResponse> handleUnauthorized(Exception ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ApiErrorResponse("UNAUTHORIZED", ex.getMessage(), Instant.now()));
    }

    @ExceptionHandler({SecurityException.class, AccessDeniedException.class})
    public ResponseEntity<ApiErrorResponse> handleForbidden(Exception ex) {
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
