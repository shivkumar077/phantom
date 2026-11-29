package io.phantom.controlplane.domain.identity;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface RbacRoleRepository extends JpaRepository<RbacRole, UUID> {

    Optional<RbacRole> findByName(String name);
}
