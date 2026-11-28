package io.phantom.controlplane.domain.topology;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TopologySnapshotRepository extends JpaRepository<TopologySnapshot, UUID> {

    Optional<TopologySnapshot> findByIdAndTopologyIdAndTenantId(UUID id, UUID topologyId, UUID tenantId);

    Optional<TopologySnapshot> findByTopologyIdAndTenantIdAndVersionNumber(
            UUID topologyId,
            UUID tenantId,
            long versionNumber
    );

    List<TopologySnapshot> findAllByTopologyIdAndTenantIdOrderByVersionNumberDesc(UUID topologyId, UUID tenantId);

    Optional<TopologySnapshot> findTopByTopologyIdAndTenantIdOrderByVersionNumberDesc(UUID topologyId, UUID tenantId);
}
