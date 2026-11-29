package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.DigitalTwinAuthException;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ApiErrorResponse;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.CreateScenarioRequest;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.ScenarioResponse;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.SimulateScenarioRequest;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.SimulationResultResponse;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.SimulationRunResponse;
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
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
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
 * Tenant- and environment-authorized REST API for non-destructive Reliability Scenario Simulation.
 */
@RestController
@RequestMapping("/api/v1/topologies/{topologyId}")
public class ReliabilitySimulationController {

    private final DigitalTwinAuthorizationService authorizationService;
    private final ReliabilitySimulationService simulationService;

    public ReliabilitySimulationController(
            DigitalTwinAuthorizationService authorizationService,
            ReliabilitySimulationService simulationService
    ) {
        this.authorizationService = authorizationService;
        this.simulationService = simulationService;
    }

    @PostMapping(
            value = "/scenarios",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ScenarioResponse> createScenario(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @Valid @RequestBody CreateScenarioRequest request
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "simulation.create", "topology:" + topologyId + ":scenarios");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(simulationService.createScenario(auth, topologyId, request));
    }

    @GetMapping(value = "/scenarios", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<ScenarioResponse>> listScenarios(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.read", "topology:" + topologyId + ":scenarios");
        return ResponseEntity.ok(simulationService.listScenarios(auth, topologyId));
    }

    @GetMapping(value = "/scenarios/{scenarioId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ScenarioResponse> getScenario(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("scenarioId") UUID scenarioId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.read", "scenario:" + scenarioId);
        return ResponseEntity.ok(simulationService.getScenario(auth, topologyId, scenarioId));
    }

    @PostMapping(
            value = "/scenarios/{scenarioId}/simulate",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<SimulationRunResponse> simulateScenario(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("scenarioId") UUID scenarioId,
            @Valid @RequestBody SimulateScenarioRequest request
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "simulation.create", "scenario:" + scenarioId + ":simulate");
        return ResponseEntity.ok(simulationService.simulateScenario(auth, topologyId, scenarioId, request));
    }

    @GetMapping(value = "/simulations/{runId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<SimulationRunResponse> getSimulationRun(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("runId") UUID runId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.read", "simulation:" + runId);
        return ResponseEntity.ok(simulationService.getSimulationRun(auth, topologyId, runId));
    }

    @GetMapping(value = "/simulations/{runId}/results", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<SimulationResultResponse> getSimulationResults(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("runId") UUID runId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.read", "simulation:" + runId + ":results");
        return ResponseEntity.ok(simulationService.getSimulationResults(auth, topologyId, runId));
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
            MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class
    })
    public ResponseEntity<ApiErrorResponse> handleBadRequest(Exception ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiErrorResponse("BAD_REQUEST", ex.getMessage(), Instant.now()));
    }
}
