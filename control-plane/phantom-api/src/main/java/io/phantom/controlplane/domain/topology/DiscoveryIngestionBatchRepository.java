package io.phantom.controlplane.domain.topology;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface DiscoveryIngestionBatchRepository extends JpaRepository<DiscoveryIngestionBatch, UUID> {

    Optional<DiscoveryIngestionBatch> findByTenantIdAndIdempotencyKey(UUID tenantId, String idempotencyKey);
}
