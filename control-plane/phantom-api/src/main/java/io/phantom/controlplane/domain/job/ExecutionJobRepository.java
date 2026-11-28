package io.phantom.controlplane.domain.job;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ExecutionJobRepository extends JpaRepository<ExecutionJob, UUID> {

    Optional<ExecutionJob> findByIdempotencyKey(String idempotencyKey);
}
