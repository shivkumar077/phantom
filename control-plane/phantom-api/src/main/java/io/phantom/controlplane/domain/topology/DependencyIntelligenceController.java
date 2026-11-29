package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.BlastRadiusRequest;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.BlastRadiusResponse;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.ComponentExposureResponse;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.DependencyQueryRequest;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.SinglePointOfFailureRequest;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.SinglePointOfFailureResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.DigitalTwinAuthException;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ApiErrorResponse;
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
import java.util.UUID;

/**
 * Tenant- and environment-authorized REST API for Digital Twin dependency intelligence,
 * blast-radius analysis, exposure scoring, and structural SPOF candidate detection.
 */
@RestController
@RequestMapping("/api/v1/topologies/{topologyId}/analysis")
public class DependencyIntelligenceController {

    private final DigitalTwinAuthorizationService authorizationService;
    private final BlastRadiusAnalysisService analysisService;

    public DependencyIntelligenceController(
            DigitalTwinAuthorizationService authorizationService,
            BlastRadiusAnalysisService analysisService
    ) {
        this.authorizationService = authorizationService;
        this.analysisService = analysisService;
    }

    @PostMapping(
            value = "/blast-radius",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<BlastRadiusResponse> analyzeBlastRadius(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @Valid @RequestBody BlastRadiusRequest request
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.read", "topology:" + topologyId + ":blast-radius");
        return ResponseEntity.ok(analysisService.analyzeBlastRadius(auth, topologyId, request));
    }

    @PostMapping(
            value = "/dependencies",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<BlastRadiusResponse> analyzeDependencies(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @Valid @RequestBody DependencyQueryRequest request
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.read", "topology:" + topologyId + ":dependencies");
        return ResponseEntity.ok(analysisService.analyzeDependencies(auth, topologyId, request));
    }

    @GetMapping(value = "/components/{componentId}/exposure", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ComponentExposureResponse> evaluateComponentExposure(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("componentId") UUID componentId
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.read", "topology:" + topologyId + ":exposure:" + componentId);
        return ResponseEntity.ok(analysisService.evaluateComponentExposure(auth, topologyId, componentId));
    }

    @PostMapping(
            value = "/single-points-of-failure",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<SinglePointOfFailureResponse> detectSinglePointsOfFailure(
            HttpServletRequest httpRequest,
            Authentication authentication,
            @RequestHeader(value = DigitalTwinController.TENANT_HEADER, required = false) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @Valid @RequestBody(required = false) SinglePointOfFailureRequest request
    ) {
        AuthorizedTenantContext auth = authorizationService.authorize(
                httpRequest, authentication, tenantId, "topology.read", "topology:" + topologyId + ":spof");
        return ResponseEntity.ok(analysisService.detectSinglePointsOfFailure(auth, topologyId, request));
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

    @ExceptionHandler({
            IllegalArgumentException.class,
            MethodArgumentNotValidException.class,
            MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class
    })
    public ResponseEntity<ApiErrorResponse> handleBadRequest(Exception ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiErrorResponse("BAD_REQUEST", ex.getMessage(), Instant.now()));
    }
}
