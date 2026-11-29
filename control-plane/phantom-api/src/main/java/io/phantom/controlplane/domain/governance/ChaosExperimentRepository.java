package io.phantom.controlplane.domain.governance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChaosExperimentRepository extends JpaRepository<ChaosExperiment, UUID> {

    Optional<ChaosExperiment> findByIdAndTopologyIdAndTenantId(UUID id, UUID topologyId, UUID tenantId);

    List<ChaosExperiment> findAllByTopologyIdAndTenantIdOrderByCreatedAtDesc(UUID topologyId, UUID tenantId);
}
