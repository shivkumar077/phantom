package io.phantom.controlplane.domain;

import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class PostgresPersistenceIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private DomainProvisioningService provisioningService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void flywayAppliesInitialMigrationAndHealthEndpointsAreUpWithoutLeakingSecrets() throws Exception {
        Integer appliedMigrations = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = true",
                Integer.class
        );
        assertThat(appliedMigrations).isGreaterThanOrEqualTo(2);

        Integer githubTables = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables "
                        + "WHERE table_schema = 'public' AND table_name IN "
                        + "('github_installations','github_repositories','github_pull_requests','github_webhook_events','execution_jobs')",
                Integer.class
        );
        assertThat(githubTables).isEqualTo(5);

        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.application").value("phantom-api"))
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(content().string(not(containsString("jdbc:postgresql"))));
    }

    @Test
    void persistsTenantProjectAndExecutionEnvironmentHierarchy() {
        Tenant tenant = provisioningService.createTenant("Acme Reliability", "acme-reliability");
        Project project = provisioningService.createProject(
                tenant.getId(), "Payments Core", "payments-core", "Core settlement pipeline");
        ExecutionEnvironment env = provisioningService.createExecutionEnvironment(
                tenant.getId(), project.getId(), "staging-eu", EnvironmentType.STAGING);

        assertThat(tenant.getId()).isNotNull();
        assertThat(project.getTenant().getId()).isEqualTo(tenant.getId());
        assertThat(env.getProject().getId()).isEqualTo(project.getId());
        assertThat(env.getTenant().getId()).isEqualTo(tenant.getId());
    }

    @Test
    void enforcesUniqueTenantSlugAndProjectSlugPerTenant() {
        Tenant tenantA = provisioningService.createTenant("Tenant One", "tenant-one");
        Tenant tenantB = provisioningService.createTenant("Tenant Two", "tenant-two");

        // Duplicate tenant slug at DB level
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO tenants (id, name, slug, status, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), "Duplicate", "tenant-one", "ACTIVE",
                Timestamp.from(Instant.now()), Timestamp.from(Instant.now())
        )).isInstanceOf(DataIntegrityViolationException.class);

        // Same project slug allowed in different tenants, rejected within same tenant
        provisioningService.createProject(tenantA.getId(), "Checkout", "checkout", null);
        Project tenantBProject = provisioningService.createProject(
                tenantB.getId(), "Checkout", "checkout", null);
        assertThat(tenantBProject.getSlug()).isEqualTo("checkout");

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO projects (id, tenant_id, name, slug, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), tenantA.getId(), "Checkout Dup", "checkout",
                Timestamp.from(Instant.now()), Timestamp.from(Instant.now())
        )).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void databaseCompositeForeignKeyPreventsCrossTenantEnvironmentReference() {
        Tenant tenantAlpha = provisioningService.createTenant("Alpha", "alpha-org");
        Tenant tenantBeta = provisioningService.createTenant("Beta", "beta-org");
        Project betaProject = provisioningService.createProject(
                tenantBeta.getId(), "Beta Service", "beta-service", null);

        // Attempt to insert an environment under tenantAlpha referencing tenantBeta's project
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO execution_environments "
                        + "(id, tenant_id, project_id, name, environment_type, status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(),
                tenantAlpha.getId(),
                betaProject.getId(),
                "cross-tenant-env",
                "STAGING",
                "ACTIVE",
                Timestamp.from(Instant.now()),
                Timestamp.from(Instant.now())
        )).isInstanceOf(DataIntegrityViolationException.class);
    }
}
