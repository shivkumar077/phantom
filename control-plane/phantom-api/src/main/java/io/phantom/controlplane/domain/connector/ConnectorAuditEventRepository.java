package io.phantom.controlplane.domain.connector;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ConnectorAuditEventRepository extends JpaRepository<ConnectorAuditEvent, UUID> {
}
