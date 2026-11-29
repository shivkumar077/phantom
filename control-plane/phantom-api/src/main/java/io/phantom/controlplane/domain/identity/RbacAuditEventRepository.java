package io.phantom.controlplane.domain.identity;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RbacAuditEventRepository extends JpaRepository<RbacAuditEvent, UUID> {

    List<RbacAuditEvent> findTop100ByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}
