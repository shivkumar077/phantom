package io.phantom.controlplane.domain.topology;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReliabilityScenarioRepository extends JpaRepository<ReliabilityScenario, UUID> {

    Optional<ReliabilityScenario> findByIdAndTopologyIdAndTenantId(UUID id, UUID topologyId, UUID tenantId);

    List<ReliabilityScenario> findAllByTopologyIdAndTenantIdOrderByCreatedAtDesc(UUID topologyId, UUID tenantId);

    boolean existsByTopologyIdAndName(UUID topologyId, String name);
}
