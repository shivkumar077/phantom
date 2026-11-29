package io.phantom.controlplane.domain.governance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ExperimentSafetyPolicyRepository extends JpaRepository<ExperimentSafetyPolicy, UUID> {

    Optional<ExperimentSafetyPolicy> findByTenantIdAndEnvironmentIsNull(UUID tenantId);

    Optional<ExperimentSafetyPolicy> findByTenantIdAndEnvironmentId(UUID tenantId, UUID environmentId);
}
