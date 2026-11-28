package io.phantom.controlplane.domain.job;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface ExecutionJobEventRepository extends JpaRepository<ExecutionJobEvent, UUID> {

    @Query("SELECT COALESCE(MAX(e.sequenceNumber), 0) FROM ExecutionJobEvent e WHERE e.job.id = :jobId")
    long findMaxSequenceNumber(@Param("jobId") UUID jobId);
}
