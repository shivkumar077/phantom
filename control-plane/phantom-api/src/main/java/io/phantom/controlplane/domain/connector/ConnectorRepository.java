package io.phantom.controlplane.domain.connector;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConnectorRepository extends JpaRepository<Connector, UUID> {

    Optional<Connector> findByCertificateFingerprint(String certificateFingerprint);

    List<Connector> findAllByTenantId(UUID tenantId);
}
