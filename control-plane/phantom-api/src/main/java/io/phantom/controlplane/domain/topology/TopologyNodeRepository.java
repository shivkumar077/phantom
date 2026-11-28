package io.phantom.controlplane.domain.topology;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TopologyNodeRepository extends JpaRepository<TopologyNode, UUID> {

    Optional<TopologyNode> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<TopologyNode> findByIdAndTopologyIdAndTenantId(UUID id, UUID topologyId, UUID tenantId);

    List<TopologyNode> findAllByTopologyIdAndTenantId(UUID topologyId, UUID tenantId);

    boolean existsByTopologyIdAndExternalResourceId(UUID topologyId, String externalResourceId);
}
