package io.phantom.controlplane.domain.topology;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TopologyObservationRepository extends JpaRepository<TopologyObservation, UUID> {

    List<TopologyObservation> findAllByTopologyIdAndTenantIdOrderByObservedAtDesc(UUID topologyId, UUID tenantId);

    List<TopologyObservation> findAllByEnvironmentIdAndTenantIdOrderByObservedAtDesc(UUID environmentId, UUID tenantId);

    List<TopologyObservation> findAllByBatchIdAndTenantId(UUID batchId, UUID tenantId);

    boolean existsByTenantIdAndEnvironmentIdAndObservationSourceAndResourceIdentifierAndObservationFingerprint(
            UUID tenantId,
            UUID environmentId,
            ObservationSource observationSource,
            String resourceIdentifier,
            String observationFingerprint
    );
}
