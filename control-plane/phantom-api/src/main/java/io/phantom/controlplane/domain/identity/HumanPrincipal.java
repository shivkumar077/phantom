package io.phantom.controlplane.domain.identity;

import java.util.Set;
import java.util.UUID;

/**
 * Verified human user principal derived strictly from an OIDC-validated JWT
 * mapped by (issuer, subject) and tenant-scoped RBAC membership.
 */
public record HumanPrincipal(
        UUID userId,
        String issuer,
        String subject,
        String displayName,
        UUID tenantId,
        Set<String> permissions
) {
    public boolean hasPermission(String permission) {
        return permissions != null && permissions.contains(permission);
    }
}
