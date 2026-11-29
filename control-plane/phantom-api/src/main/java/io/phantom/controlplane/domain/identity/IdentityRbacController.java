package io.phantom.controlplane.domain.identity;

import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ApiErrorResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinController;
import io.phantom.controlplane.domain.topology.TopologyConflictException;
import io.phantom.controlplane.domain.topology.TopologyNotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Human OIDC-authenticated REST API for identity inspection, tenant membership, and RBAC management (M9.3).
 */
@RestController
@RequestMapping("/api/v1")
public class IdentityRbacController {

    private final HumanIdentityService identityService;

    public IdentityRbacController(HumanIdentityService identityService) {
        this.identityService = identityService;
    }

    @GetMapping("/me")
    public ResponseEntity<UserProfileResponse> getCurrentUser(Authentication authentication) {
        PhantomUser user = identityService.resolveAuthenticatedUser(authentication);
        return ResponseEntity.ok(new UserProfileResponse(
                user.getId(),
                user.getDisplayName(),
                user.getEmail(),
                user.isActive(),
                user.getCreatedAt()
        ));
    }

    @GetMapping("/me/memberships")
    public ResponseEntity<List<MembershipResponse>> listMyMemberships(Authentication authentication) {
        List<MembershipResponse> responses = identityService.listUserMemberships(authentication).stream()
                .map(IdentityRbacController::toMembershipResponse)
                .toList();
        return ResponseEntity.ok(responses);
    }

    @GetMapping("/tenants/{tenantId}/members")
    public ResponseEntity<List<MembershipResponse>> listTenantMembers(
            Authentication authentication,
            @PathVariable("tenantId") UUID tenantId
    ) {
        List<MembershipResponse> responses = identityService.listTenantMembers(authentication, tenantId).stream()
                .map(IdentityRbacController::toMembershipResponse)
                .toList();
        return ResponseEntity.ok(responses);
    }

    @PutMapping("/tenants/{tenantId}/members/{membershipId}/roles")
    public ResponseEntity<MembershipResponse> assignRoles(
            Authentication authentication,
            @PathVariable("tenantId") UUID tenantId,
            @PathVariable("membershipId") UUID membershipId,
            @Valid @RequestBody AssignRolesRequest request
    ) {
        TenantMembership updated = identityService.assignRoles(
                authentication,
                tenantId,
                membershipId,
                request.roles()
        );
        return ResponseEntity.ok(toMembershipResponse(updated));
    }

    @PutMapping("/tenants/{tenantId}/members/{membershipId}/status")
    public ResponseEntity<MembershipResponse> updateMembershipStatus(
            Authentication authentication,
            @PathVariable("tenantId") UUID tenantId,
            @PathVariable("membershipId") UUID membershipId,
            @Valid @RequestBody UpdateMembershipStatusRequest request
    ) {
        TenantMembership updated = identityService.updateMembershipStatus(
                authentication,
                tenantId,
                membershipId,
                request.status()
        );
        return ResponseEntity.ok(toMembershipResponse(updated));
    }

    @GetMapping("/roles")
    public ResponseEntity<List<RoleResponse>> listRoles(Authentication authentication) {
        identityService.resolveAuthenticatedUser(authentication);
        List<RoleResponse> roles = identityService.listAllRoles().stream()
                .map(role -> new RoleResponse(
                        role.getId(),
                        role.getName(),
                        role.getDescription(),
                        role.isSystemRole(),
                        role.getPermissions().stream()
                                .map(RbacPermission::getName)
                                .sorted()
                                .toList()
                ))
                .toList();
        return ResponseEntity.ok(roles);
    }

    @GetMapping("/rbac/audit-events")
    public ResponseEntity<List<RbacAuditEventResponse>> listRbacAuditEvents(
            Authentication authentication,
            @RequestHeader(DigitalTwinController.TENANT_HEADER) UUID tenantId
    ) {
        List<RbacAuditEventResponse> events = identityService.listRbacAuditEvents(authentication, tenantId).stream()
                .map(ev -> new RbacAuditEventResponse(
                        ev.getId(),
                        ev.getTenantId(),
                        ev.getActorUserId(),
                        ev.getAction(),
                        ev.getTargetResource(),
                        ev.getOutcome(),
                        ev.getCreatedAt()
                ))
                .toList();
        return ResponseEntity.ok(events);
    }

    private static MembershipResponse toMembershipResponse(TenantMembership membership) {
        Set<String> roleNames = membership.getRoles().stream()
                .map(RbacRole::getName)
                .collect(Collectors.toUnmodifiableSet());
        Set<String> permissions = membership.getRoles().stream()
                .flatMap(role -> role.getPermissions().stream())
                .map(RbacPermission::getName)
                .collect(Collectors.toUnmodifiableSet());
        return new MembershipResponse(
                membership.getId(),
                membership.getTenant().getId(),
                membership.getUser().getId(),
                membership.getUser().getDisplayName(),
                membership.getUser().getEmail(),
                membership.getStatus(),
                roleNames.stream().sorted().toList(),
                permissions.stream().sorted().toList(),
                membership.getCreatedAt()
        );
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiErrorResponse> handleUnauthorized(AuthenticationException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ApiErrorResponse("unauthorized", ex.getMessage(), Instant.now()));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleForbidden(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ApiErrorResponse("forbidden", ex.getMessage(), Instant.now()));
    }

    @ExceptionHandler(TopologyNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound(TopologyNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ApiErrorResponse("not_found", ex.getMessage(), Instant.now()));
    }

    @ExceptionHandler(TopologyConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleConflict(TopologyConflictException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ApiErrorResponse("conflict", ex.getMessage(), Instant.now()));
    }

    @ExceptionHandler({
            IllegalArgumentException.class,
            MethodArgumentNotValidException.class,
            MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class
    })
    public ResponseEntity<ApiErrorResponse> handleBadRequest(Exception ex) {
        return ResponseEntity.badRequest()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ApiErrorResponse("bad_request", ex.getMessage(), Instant.now()));
    }

    public record AssignRolesRequest(@NotEmpty Set<String> roles) {
    }

    public record UpdateMembershipStatusRequest(@NotNull MembershipStatus status) {
    }

    public record UserProfileResponse(
            UUID userId,
            String displayName,
            String email,
            boolean active,
            Instant createdAt
    ) {
    }

    public record MembershipResponse(
            UUID membershipId,
            UUID tenantId,
            UUID userId,
            String userDisplayName,
            String userEmail,
            MembershipStatus status,
            List<String> roles,
            List<String> permissions,
            Instant createdAt
    ) {
    }

    public record RoleResponse(
            UUID id,
            String name,
            String description,
            boolean systemRole,
            List<String> permissions
    ) {
    }

    public record RbacAuditEventResponse(
            UUID id,
            UUID tenantId,
            UUID actorUserId,
            String action,
            String targetResource,
            String outcome,
            Instant createdAt
    ) {
    }
}
