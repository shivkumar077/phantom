package io.phantom.controlplane.domain.topology;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TopologyRepository extends JpaRepository<Topology, UUID> {

    Optional<Topology> findByIdAndTenantId(UUID id, UUID tenantId);

    List<Topology> findAllByTenantIdAndProjectId(UUID tenantId, UUID projectId);

    boolean existsByEnvironmentIdAndName(UUID environmentId, String name);
}
