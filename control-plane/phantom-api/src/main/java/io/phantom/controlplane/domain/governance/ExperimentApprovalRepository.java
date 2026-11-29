package io.phantom.controlplane.domain.governance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ExperimentApprovalRepository extends JpaRepository<ExperimentApproval, UUID> {

    Optional<ExperimentApproval> findByIdAndExperimentIdAndTenantId(UUID id, UUID experimentId, UUID tenantId);

    List<ExperimentApproval> findAllByExperimentIdAndExperimentVersionAndTenantId(
            UUID experimentId,
            long experimentVersion,
            UUID tenantId
    );
}
