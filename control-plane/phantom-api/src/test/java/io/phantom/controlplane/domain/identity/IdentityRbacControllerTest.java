package io.phantom.controlplane.domain.identity;

import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IdentityRbacController.class)
@Import(SecurityConfiguration.class)
class IdentityRbacControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private HumanIdentityService identityService;

    @Test
    void enforcesOidcAndServesIdentityAndRbacEndpoints() throws Exception {
        // Unauthenticated -> 401
        mockMvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized());

        Jwt jwt = Jwt.withTokenValue("tok")
                .header("alg", "RS256")
                .issuer("https://idp.example")
                .subject("sub-alice")
                .audience(List.of("phantom-api"))
                .issuedAt(Instant.now().minusSeconds(10))
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        when(jwtDecoder.decode("tok")).thenReturn(jwt);

        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        Tenant tenant = new Tenant(tenantId, "Acme", "acme", TenantStatus.ACTIVE);
        PhantomUser alice = new PhantomUser(userId, "Alice", "alice@acme.io", true);
        RbacPermission perm = new RbacPermission(UUID.randomUUID(), "role.manage", "Manage roles");
        RbacRole admin = new RbacRole(UUID.randomUUID(), "TENANT_ADMIN", "Admin", true, Set.of(perm));
        TenantMembership membership = new TenantMembership(
                membershipId, tenant, alice, MembershipStatus.ACTIVE, Set.of(admin));

        when(identityService.resolveAuthenticatedUser(any())).thenReturn(alice);
        when(identityService.listUserMemberships(any())).thenReturn(List.of(membership));
        when(identityService.listTenantMembers(any(), eq(tenantId))).thenReturn(List.of(membership));
        when(identityService.assignRoles(any(), eq(tenantId), eq(membershipId), eq(Set.of("TENANT_ADMIN"))))
                .thenReturn(membership);
        when(identityService.updateMembershipStatus(any(), eq(tenantId), eq(membershipId), eq(MembershipStatus.SUSPENDED)))
                .thenThrow(new AccessDeniedException("Missing membership.manage"));
        when(identityService.listAllRoles()).thenReturn(List.of(admin));

        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer tok"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Alice"));

        mockMvc.perform(get("/api/v1/me/memberships").header("Authorization", "Bearer tok"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].roles[0]").value("TENANT_ADMIN"));

        mockMvc.perform(get("/api/v1/tenants/{id}/members", tenantId).header("Authorization", "Bearer tok"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].userEmail").value("alice@acme.io"));

        mockMvc.perform(put("/api/v1/tenants/{t}/members/{m}/roles", tenantId, membershipId)
                        .header("Authorization", "Bearer tok")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[\"TENANT_ADMIN\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.permissions[0]").value("role.manage"));

        mockMvc.perform(put("/api/v1/tenants/{t}/members/{m}/status", tenantId, membershipId)
                        .header("Authorization", "Bearer tok")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/roles").header("Authorization", "Bearer tok"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("TENANT_ADMIN"));
    }
}
