package io.phantom.controlplane.domain.governance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ExperimentPolicyEvaluationRepository extends JpaRepository<ExperimentPolicyEvaluation, UUID> {

    Optional<ExperimentPolicyEvaluation> findTopByExperimentIdAndTenantIdOrderByEvaluatedAtDesc(
            UUID experimentId,
            UUID tenantId
    );
}
