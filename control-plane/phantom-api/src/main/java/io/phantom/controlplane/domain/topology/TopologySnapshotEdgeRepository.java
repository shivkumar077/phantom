package io.phantom.controlplane.domain.topology;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TopologySnapshotEdgeRepository extends JpaRepository<TopologySnapshotEdge, UUID> {

    List<TopologySnapshotEdge> findAllBySnapshotId(UUID snapshotId);
}
