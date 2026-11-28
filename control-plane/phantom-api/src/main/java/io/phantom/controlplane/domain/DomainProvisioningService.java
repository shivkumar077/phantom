package io.phantom.controlplane.domain;

import io.phantom.controlplane.domain.environment.EnvironmentStatus;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.environment.ExecutionEnvironmentRepository;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.project.ProjectRepository;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantRepository;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Internal transactional service for provisioning core PHANTOM domain entities.
 * Not exposed over unauthenticated public HTTP endpoints.
 */
@Service
public class DomainProvisioningService {

    private final TenantRepository tenantRepository;
    private final ProjectRepository projectRepository;
    private final ExecutionEnvironmentRepository environmentRepository;

    public DomainProvisioningService(
            TenantRepository tenantRepository,
            ProjectRepository projectRepository,
            ExecutionEnvironmentRepository environmentRepository
    ) {
        this.tenantRepository = tenantRepository;
        this.projectRepository = projectRepository;
        this.environmentRepository = environmentRepository;
    }

    @Transactional
    public Tenant createTenant(String name, String slug) {
        if (tenantRepository.existsBySlug(slug)) {
            throw new IllegalStateException("Tenant slug already exists: " + slug);
        }
        Tenant tenant = new Tenant(UUID.randomUUID(), name, slug, TenantStatus.ACTIVE);
        return tenantRepository.save(tenant);
    }

    @Transactional
    public Project createProject(UUID tenantId, String name, String slug, String description) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new IllegalArgumentException("Tenant not found: " + tenantId));
        if (projectRepository.existsByTenantIdAndSlug(tenantId, slug)) {
            throw new IllegalStateException(
                    "Project slug '" + slug + "' already exists for tenant " + tenantId
            );
        }
        Project project = new Project(UUID.randomUUID(), tenant, name, slug, description);
        return projectRepository.save(project);
    }

    @Transactional
    public ExecutionEnvironment createExecutionEnvironment(
            UUID tenantId,
            UUID projectId,
            String name,
            EnvironmentType environmentType
    ) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new IllegalArgumentException("Tenant not found: " + tenantId));
        Project project = projectRepository.findByIdAndTenantId(projectId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Project " + projectId + " not found for tenant " + tenantId
                ));
        if (environmentRepository.existsByProjectIdAndName(projectId, name)) {
            throw new IllegalStateException(
                    "Environment name '" + name + "' already exists for project " + projectId
            );
        }
        ExecutionEnvironment environment = new ExecutionEnvironment(
                UUID.randomUUID(),
                tenant,
                project,
                name,
                environmentType,
                EnvironmentStatus.ACTIVE
        );
        return environmentRepository.save(environment);
    }
}
