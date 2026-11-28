package io.phantom.controlplane.domain.topology;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReconciliationRunRepository extends JpaRepository<ReconciliationRun, UUID> {

    Optional<ReconciliationRun> findByTenantIdAndIdempotencyKey(UUID tenantId, String idempotencyKey);

    Optional<ReconciliationRun> findByIdAndTopologyIdAndTenantId(UUID id, UUID topologyId, UUID tenantId);

    List<ReconciliationRun> findAllByTopologyIdAndTenantIdOrderByStartedAtDesc(UUID topologyId, UUID tenantId);
}
