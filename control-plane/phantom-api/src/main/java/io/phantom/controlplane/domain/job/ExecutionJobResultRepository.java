package io.phantom.controlplane.domain.job;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ExecutionJobResultRepository extends JpaRepository<ExecutionJobResult, UUID> {

    Optional<ExecutionJobResult> findByJobIdAndAttemptNumber(UUID jobId, int attemptNumber);
}
