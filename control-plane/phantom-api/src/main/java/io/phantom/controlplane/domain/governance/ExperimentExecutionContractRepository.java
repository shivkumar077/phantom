package io.phantom.controlplane.domain.governance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ExperimentExecutionContractRepository extends JpaRepository<ExperimentExecutionContract, UUID> {

    Optional<ExperimentExecutionContract> findTopByExperimentIdAndExperimentVersionAndTenantIdOrderByIssuedAtDesc(
            UUID experimentId,
            long experimentVersion,
            UUID tenantId
    );
}
