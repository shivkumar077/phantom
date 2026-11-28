package io.phantom.controlplane.domain.topology;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TopologyRepository extends JpaRepository<Topology, UUID> {

    Optional<Topology> findByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Topology t WHERE t.id = :id AND t.tenant.id = :tenantId")
    Optional<Topology> findByIdAndTenantIdForUpdate(@Param("id") UUID id, @Param("tenantId") UUID tenantId);

    List<Topology> findAllByTenantIdAndProjectId(UUID tenantId, UUID projectId);

    boolean existsByEnvironmentIdAndName(UUID environmentId, String name);
}
