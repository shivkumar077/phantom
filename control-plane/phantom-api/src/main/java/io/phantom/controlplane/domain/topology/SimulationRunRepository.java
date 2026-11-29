package io.phantom.controlplane.domain.topology;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SimulationRunRepository extends JpaRepository<SimulationRun, UUID> {

    Optional<SimulationRun> findByTenantIdAndIdempotencyKey(UUID tenantId, String idempotencyKey);

    Optional<SimulationRun> findByIdAndTopologyIdAndTenantId(UUID id, UUID topologyId, UUID tenantId);

    List<SimulationRun> findAllByTopologyIdAndTenantIdOrderByStartedAtDesc(UUID topologyId, UUID tenantId);
}
