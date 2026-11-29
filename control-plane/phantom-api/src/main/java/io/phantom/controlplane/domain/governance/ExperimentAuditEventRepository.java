package io.phantom.controlplane.domain.governance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ExperimentAuditEventRepository extends JpaRepository<ExperimentAuditEvent, UUID> {

    List<ExperimentAuditEvent> findAllByExperimentIdAndTenantIdOrderByCreatedAtAsc(
            UUID experimentId,
            UUID tenantId
    );
}
