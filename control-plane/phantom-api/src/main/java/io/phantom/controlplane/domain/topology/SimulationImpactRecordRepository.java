package io.phantom.controlplane.domain.topology;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SimulationImpactRecordRepository extends JpaRepository<SimulationImpactRecord, UUID> {

    List<SimulationImpactRecord> findAllBySimulationRunIdOrderByDepthAscDisplayNameAsc(UUID simulationRunId);
}
