package io.phantom.controlplane.domain;

import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.environment.ExecutionEnvironmentRepository;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.project.ProjectRepository;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantRepository;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DomainProvisioningServiceTest {

    private final TenantRepository tenantRepository = mock(TenantRepository.class);
    private final ProjectRepository projectRepository = mock(ProjectRepository.class);
    private final ExecutionEnvironmentRepository environmentRepository =
            mock(ExecutionEnvironmentRepository.class);
    private final DomainProvisioningService service = new DomainProvisioningService(
            tenantRepository,
            projectRepository,
            environmentRepository
    );

    @Test
    void createTenantRejectsDuplicateSlug() {
        when(tenantRepository.existsBySlug("acme")).thenReturn(true);

        assertThatThrownBy(() -> service.createTenant("Acme Corp", "acme"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("acme");
    }

    @Test
    void createProjectRejectsMissingTenant() {
        UUID missingTenantId = UUID.randomUUID();
        when(tenantRepository.findById(missingTenantId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createProject(missingTenantId, "Core", "core", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Tenant not found");
    }

    @Test
    void createExecutionEnvironmentRejectsCrossTenantProject() {
        UUID tenantAId = UUID.randomUUID();
        Tenant tenantA = new Tenant(tenantAId, "Tenant A", "tenant-a", TenantStatus.ACTIVE);
        UUID foreignProjectId = UUID.randomUUID();

        when(tenantRepository.findById(tenantAId)).thenReturn(Optional.of(tenantA));
        when(projectRepository.findByIdAndTenantId(foreignProjectId, tenantAId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createExecutionEnvironment(
                tenantAId, foreignProjectId, "staging", EnvironmentType.STAGING))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not found for tenant");
    }

    @Test
    void createExecutionEnvironmentSucceedsForValidHierarchy() {
        UUID tenantId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        Tenant tenant = new Tenant(tenantId, "Acme", "acme", TenantStatus.ACTIVE);
        Project project = new Project(projectId, tenant, "Core API", "core-api", "Primary service");

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(projectRepository.findByIdAndTenantId(projectId, tenantId))
                .thenReturn(Optional.of(project));
        when(environmentRepository.existsByProjectIdAndName(projectId, "staging")).thenReturn(false);
        when(environmentRepository.save(any(ExecutionEnvironment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ExecutionEnvironment env = service.createExecutionEnvironment(
                tenantId, projectId, "staging", EnvironmentType.STAGING);

        assertThat(env.getTenant().getId()).isEqualTo(tenantId);
        assertThat(env.getProject().getId()).isEqualTo(projectId);
        assertThat(env.getEnvironmentType()).isEqualTo(EnvironmentType.STAGING);
    }
}
