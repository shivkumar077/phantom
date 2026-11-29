package io.phantom.controlplane.domain.environment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ExecutionEnvironmentRepository extends JpaRepository<ExecutionEnvironment, UUID> {

    boolean existsByProjectIdAndName(UUID projectId, String name);

    Optional<ExecutionEnvironment> findByIdAndTenantId(UUID id, UUID tenantId);

    List<ExecutionEnvironment> findAllByTenantIdAndProjectId(UUID tenantId, UUID projectId);

    List<ExecutionEnvironment> findAllByTenantId(UUID tenantId);
}
