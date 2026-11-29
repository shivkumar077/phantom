package io.phantom.controlplane.domain.identity;

import io.phantom.controlplane.domain.connector.Connector;
import io.phantom.controlplane.domain.connector.ConnectorRepository;
import io.phantom.controlplane.domain.connector.ConnectorStatus;
import io.phantom.controlplane.domain.environment.EnvironmentStatus;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.environment.ExecutionEnvironmentRepository;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.project.ProjectRepository;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ApiErrorResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinController;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Human OIDC-authenticated, tenant-scoped catalog endpoints for projects, execution environments,
 * and registered connectors (M10.3). Never exposes connector private keys or certificate fingerprints.
 */
@RestController
@RequestMapping("/api/v1")
public class WorkspaceCatalogController {

    private final HumanIdentityService identityService;
    private final ProjectRepository projectRepository;
    private final ExecutionEnvironmentRepository environmentRepository;
    private final ConnectorRepository connectorRepository;

    public WorkspaceCatalogController(
            HumanIdentityService identityService,
            ProjectRepository projectRepository,
            ExecutionEnvironmentRepository environmentRepository,
            ConnectorRepository connectorRepository
    ) {
        this.identityService = identityService;
        this.projectRepository = projectRepository;
        this.environmentRepository = environmentRepository;
        this.connectorRepository = connectorRepository;
    }

    @GetMapping(value = "/projects", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<ProjectSummaryResponse>> listProjects(
            Authentication authentication,
            @RequestHeader(DigitalTwinController.TENANT_HEADER) UUID tenantId
    ) {
        HumanPrincipal principal = identityService.authorizeTenantAction(
                authentication, tenantId, "project.read", "tenant:" + tenantId + ":projects");
        List<ProjectSummaryResponse> projects = projectRepository.findAllByTenantId(principal.tenantId())
                .stream()
                .map(p -> new ProjectSummaryResponse(
                        p.getId(), p.getTenant().getId(), p.getName(), p.getSlug(),
                        p.getDescription(), p.getCreatedAt()))
                .toList();
        return ResponseEntity.ok(projects);
    }

    @GetMapping(value = "/environments", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<EnvironmentSummaryResponse>> listEnvironments(
            Authentication authentication,
            @RequestHeader(DigitalTwinController.TENANT_HEADER) UUID tenantId,
            @RequestParam(value = "projectId", required = false) UUID projectId
    ) {
        HumanPrincipal principal = identityService.authorizeTenantAction(
                authentication, tenantId, "project.read", "tenant:" + tenantId + ":environments");
        List<ExecutionEnvironment> envs = projectId != null
                ? environmentRepository.findAllByTenantIdAndProjectId(principal.tenantId(), projectId)
                : environmentRepository.findAllByTenantId(principal.tenantId());
        return ResponseEntity.ok(envs.stream()
                .map(e -> new EnvironmentSummaryResponse(
                        e.getId(), e.getTenant().getId(), e.getProject().getId(),
                        e.getName(), e.getEnvironmentType(), e.getStatus()))
                .toList());
    }

    @GetMapping(value = "/connectors", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<ConnectorSummaryResponse>> listConnectors(
            Authentication authentication,
            @RequestHeader(DigitalTwinController.TENANT_HEADER) UUID tenantId
    ) {
        HumanPrincipal principal = identityService.authorizeTenantAction(
                authentication, tenantId, "topology.read", "tenant:" + tenantId + ":connectors");
        List<ConnectorSummaryResponse> connectors = connectorRepository.findAllByTenantId(principal.tenantId())
                .stream()
                .map(c -> new ConnectorSummaryResponse(
                        c.getId(),
                        c.getTenant().getId(),
                        c.getProject() != null ? c.getProject().getId() : null,
                        c.getEnvironment().getId(),
                        c.getEnvironment().getName(),
                        c.getStatus(),
                        c.getConnectorVersion(),
                        c.getProtocolVersion(),
                        c.getCapabilities(),
                        c.getLastHeartbeatAt()
                ))
                .toList();
        return ResponseEntity.ok(connectors);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiErrorResponse> handleUnauthorized(AuthenticationException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ApiErrorResponse("unauthorized", ex.getMessage(), Instant.now()));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleForbidden(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ApiErrorResponse("forbidden", ex.getMessage(), Instant.now()));
    }

    public record ProjectSummaryResponse(
            UUID id,
            UUID tenantId,
            String name,
            String slug,
            String repositoryUrl,
            Instant createdAt
    ) {
    }

    public record EnvironmentSummaryResponse(
            UUID id,
            UUID tenantId,
            UUID projectId,
            String name,
            EnvironmentType environmentType,
            EnvironmentStatus status
    ) {
    }

    public record ConnectorSummaryResponse(
            UUID id,
            UUID tenantId,
            UUID projectId,
            UUID environmentId,
            String environmentName,
            ConnectorStatus status,
            String connectorVersion,
            String protocolVersion,
            String capabilities,
            Instant lastHeartbeatAt
    ) {
    }
}
