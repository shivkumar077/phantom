package io.phantom.controlplane.domain.job;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ExecutionJobRepository extends JpaRepository<ExecutionJob, UUID> {

    Optional<ExecutionJob> findByIdempotencyKey(String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT j FROM ExecutionJob j
            WHERE j.tenant.id = :tenantId
              AND j.environment.id = :environmentId
              AND (j.jobStatus = 'QUEUED'
                   OR (j.jobStatus = 'DISPATCHED' AND j.leaseExpiresAt < :now))
            ORDER BY j.createdAt ASC
            """)
    List<ExecutionJob> findEligibleForDispatch(
            @Param("tenantId") UUID tenantId,
            @Param("environmentId") UUID environmentId,
            @Param("now") Instant now,
            Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT j FROM ExecutionJob j WHERE j.id = :jobId")
    Optional<ExecutionJob> findByIdForUpdate(@Param("jobId") UUID jobId);
}
