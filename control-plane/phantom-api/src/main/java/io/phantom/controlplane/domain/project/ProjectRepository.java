package io.phantom.controlplane.domain.project;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectRepository extends JpaRepository<Project, UUID> {

    boolean existsByTenantIdAndSlug(UUID tenantId, String slug);

    Optional<Project> findByIdAndTenantId(UUID id, UUID tenantId);

    List<Project> findAllByTenantId(UUID tenantId);
}
