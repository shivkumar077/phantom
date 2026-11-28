package io.phantom.controlplane.domain.environment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ExecutionEnvironmentRepository extends JpaRepository<ExecutionEnvironment, UUID> {

    boolean existsByProjectIdAndName(UUID projectId, String name);

    List<ExecutionEnvironment> findAllByTenantIdAndProjectId(UUID tenantId, UUID projectId);
}
