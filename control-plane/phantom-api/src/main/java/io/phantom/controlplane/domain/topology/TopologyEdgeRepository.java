package io.phantom.controlplane.domain.topology;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TopologyEdgeRepository extends JpaRepository<TopologyEdge, UUID> {

    Optional<TopologyEdge> findByIdAndTopologyIdAndTenantId(UUID id, UUID topologyId, UUID tenantId);

    List<TopologyEdge> findAllByTopologyIdAndTenantId(UUID topologyId, UUID tenantId);

    boolean existsByTopologyIdAndSourceNodeIdAndTargetNodeIdAndRelationshipType(
            UUID topologyId,
            UUID sourceNodeId,
            UUID targetNodeId,
            RelationshipType relationshipType
    );
}
