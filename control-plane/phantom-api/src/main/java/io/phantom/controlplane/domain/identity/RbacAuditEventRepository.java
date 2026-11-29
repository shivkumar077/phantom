package io.phantom.controlplane.domain.identity;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface RbacAuditEventRepository extends JpaRepository<RbacAuditEvent, UUID> {
}
