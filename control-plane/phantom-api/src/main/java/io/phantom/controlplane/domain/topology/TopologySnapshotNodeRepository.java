package io.phantom.controlplane.domain.topology;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TopologySnapshotNodeRepository extends JpaRepository<TopologySnapshotNode, UUID> {

    List<TopologySnapshotNode> findAllBySnapshotId(UUID snapshotId);
}
