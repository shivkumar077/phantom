package io.phantom.controlplane.domain.identity;

import io.phantom.controlplane.domain.topology.TopologyNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Resolves OIDC JWTs into canonical {@link PhantomUser}s via (issuer, subject),
 * enforces active tenant memberships and RBAC permissions at service boundaries,
 * and records immutable {@link RbacAuditEvent}s.
 */
@Service
public class HumanIdentityService {

    private final ExternalIdentityRepository externalIdentityRepository;
    private final TenantMembershipRepository membershipRepository;
    private final RbacRoleRepository roleRepository;
    private final RbacAuditEventRepository auditRepository;
    private final Clock clock;

    @Autowired
    public HumanIdentityService(
            ExternalIdentityRepository externalIdentityRepository,
            TenantMembershipRepository membershipRepository,
            RbacRoleRepository roleRepository,
            RbacAuditEventRepository auditRepository
    ) {
        this(externalIdentityRepository, membershipRepository, roleRepository, auditRepository, Clock.systemUTC());
    }

    HumanIdentityService(
            ExternalIdentityRepository externalIdentityRepository,
            TenantMembershipRepository membershipRepository,
            RbacRoleRepository roleRepository,
            RbacAuditEventRepository auditRepository,
            Clock clock
    ) {
        this.externalIdentityRepository = externalIdentityRepository;
        this.membershipRepository = membershipRepository;
        this.roleRepository = roleRepository;
        this.auditRepository = auditRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PhantomUser resolveAuthenticatedUser(Authentication authentication) {
        if (!(authentication instanceof JwtAuthenticationToken jwtAuth) || !authentication.isAuthenticated()) {
            throw new InsufficientAuthenticationException("Valid human OIDC JWT authentication is required");
        }
        Jwt jwt = jwtAuth.getToken();
        String issuer = jwt.getIssuer() != null ? jwt.getIssuer().toString() : jwt.getClaimAsString("iss");
        String subject = jwt.getSubject();
        if (issuer == null || issuer.isBlank() || subject == null || subject.isBlank()) {
            throw new InsufficientAuthenticationException("JWT is missing required issuer or subject claims");
        }

        ExternalIdentity ext = externalIdentityRepository.findByIssuerAndSubject(issuer, subject)
                .orElseThrow(() -> new AccessDeniedException(
                        "No PHANTOM user mapped for issuer/subject"));
        PhantomUser user = ext.getUser();
        if (!user.isActive()) {
            throw new AccessDeniedException("User account is deactivated");
        }
        return user;
    }

    @Transactional
    public HumanPrincipal authorizeTenantAction(
            Authentication authentication,
            UUID tenantId,
            String requiredPermission,
            String targetResource
    ) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(requiredPermission, "requiredPermission must not be null");

        PhantomUser user = resolveAuthenticatedUser(authentication);
        TenantMembership membership = membershipRepository.findByTenantIdAndUserId(tenantId, user.getId())
                .orElse(null);

        if (membership == null || membership.getStatus() != MembershipStatus.ACTIVE) {
            recordAudit(tenantId, user.getId(), requiredPermission, targetResource, "DENIED",
                    Map.of("reason", membership == null ? "no_membership" : "membership_" + membership.getStatus()));
            throw new AccessDeniedException("User does not have an ACTIVE membership in tenant " + tenantId);
        }

        Set<String> permissions = new LinkedHashSet<>();
        for (RbacRole role : membership.getRoles()) {
            for (RbacPermission perm : role.getPermissions()) {
                permissions.add(perm.getName());
            }
        }

        if (!permissions.contains(requiredPermission)) {
            recordAudit(tenantId, user.getId(), requiredPermission, targetResource, "DENIED",
                    Map.of("reason", "missing_permission"));
            throw new AccessDeniedException(
                    "Missing required permission '" + requiredPermission + "' in tenant " + tenantId);
        }

        Jwt jwt = ((JwtAuthenticationToken) authentication).getToken();
        String issuer = jwt.getIssuer() != null ? jwt.getIssuer().toString() : jwt.getClaimAsString("iss");
        recordAudit(tenantId, user.getId(), requiredPermission, targetResource, "ALLOWED", Map.of());

        return new HumanPrincipal(
                user.getId(),
                issuer,
                jwt.getSubject(),
                user.getDisplayName(),
                tenantId,
                Set.copyOf(permissions)
        );
    }

    @Transactional(readOnly = true)
    public List<TenantMembership> listUserMemberships(Authentication authentication) {
        PhantomUser user = resolveAuthenticatedUser(authentication);
        return membershipRepository.findAllByUserId(user.getId());
    }

    @Transactional
    public List<TenantMembership> listTenantMembers(Authentication authentication, UUID tenantId) {
        authorizeTenantAction(authentication, tenantId, "membership.manage", "tenant:" + tenantId + ":members");
        return membershipRepository.findAllByTenantId(tenantId);
    }

    @Transactional
    public TenantMembership assignRoles(
            Authentication authentication,
            UUID tenantId,
            UUID membershipId,
            Set<String> roleNames
    ) {
        authorizeTenantAction(authentication, tenantId, "role.manage", "membership:" + membershipId);
        TenantMembership target = membershipRepository.findById(membershipId)
                .filter(m -> Objects.equals(m.getTenant().getId(), tenantId))
                .orElseThrow(() -> new TopologyNotFoundException("Membership not found in tenant: " + membershipId));

        Set<RbacRole> resolvedRoles = new LinkedHashSet<>();
        for (String roleName : roleNames) {
            RbacRole role = roleRepository.findByName(roleName.trim())
                    .orElseThrow(() -> new IllegalArgumentException("Unknown RBAC role: " + roleName));
            resolvedRoles.add(role);
        }
        target.replaceRoles(resolvedRoles);
        return membershipRepository.save(target);
    }

    @Transactional
    public TenantMembership updateMembershipStatus(
            Authentication authentication,
            UUID tenantId,
            UUID membershipId,
            MembershipStatus newStatus
    ) {
        authorizeTenantAction(authentication, tenantId, "membership.manage", "membership:" + membershipId);
        TenantMembership target = membershipRepository.findById(membershipId)
                .filter(m -> Objects.equals(m.getTenant().getId(), tenantId))
                .orElseThrow(() -> new TopologyNotFoundException("Membership not found in tenant: " + membershipId));
        target.updateStatus(newStatus);
        return membershipRepository.save(target);
    }

    @Transactional(readOnly = true)
    public List<RbacRole> listAllRoles() {
        return roleRepository.findAll();
    }

    @Transactional
    public List<RbacAuditEvent> listRbacAuditEvents(Authentication authentication, UUID tenantId) {
        authorizeTenantAction(authentication, tenantId, "audit.read", "rbac:audit-events");
        return auditRepository.findTop100ByTenantIdOrderByCreatedAtDesc(tenantId);
    }

    private void recordAudit(
            UUID tenantId,
            UUID actorUserId,
            String action,
            String targetResource,
            String outcome,
            Map<String, String> details
    ) {
        auditRepository.save(new RbacAuditEvent(
                UUID.randomUUID(),
                tenantId,
                actorUserId,
                action,
                targetResource,
                outcome,
                details,
                Instant.now(clock)
        ));
    }
}
