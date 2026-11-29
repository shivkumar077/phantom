package io.phantom.controlplane.domain.governance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ExperimentVersionRepository extends JpaRepository<ExperimentVersion, UUID> {
}
