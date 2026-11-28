package io.phantom.controlplane.integrations.pcp.service;

import io.phantom.controlplane.domain.connector.Connector;
import io.phantom.controlplane.domain.connector.ConnectorRepository;
import io.phantom.controlplane.domain.topology.ComponentLifecycleState;
import io.phantom.controlplane.domain.topology.ComponentType;
import io.phantom.controlplane.domain.topology.DiscoveryIngestionBatch;
import io.phantom.controlplane.domain.topology.DiscoveryIngestionBatchRepository;
import io.phantom.controlplane.domain.topology.ObservationSource;
import io.phantom.controlplane.domain.topology.TopologyMetadataSanitizer;
import io.phantom.controlplane.domain.topology.TopologyObservation;
import io.phantom.controlplane.domain.topology.TopologyObservationRepository;
import io.phantom.controlplane.integrations.pcp.security.ConnectorPrincipal;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts.IngestObservationsBatchRequest;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts.IngestObservationsBatchResponse;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts.ObservationItemDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Transactional, idempotent control-plane ingestion service for customer-side
 * infrastructure observations submitted over mTLS-authenticated PCP v1.
 */
@Service
public class DiscoveryIngestionService {

    public static final int MAX_BATCH_OBSERVATIONS = 100;
    private static final Set<String> ALLOWED_PROVENANCE = Set.of(
            "DIRECTLY_OBSERVED", "EXPLICIT_CONFIG_RELATIONSHIP", "INFERRED_RELATIONSHIP"
    );

    private final ConnectorRepository connectorRepository;
    private final DiscoveryIngestionBatchRepository batchRepository;
    private final TopologyObservationRepository observationRepository;

    public DiscoveryIngestionService(
            ConnectorRepository connectorRepository,
            DiscoveryIngestionBatchRepository batchRepository,
            TopologyObservationRepository observationRepository
    ) {
        this.connectorRepository = connectorRepository;
        this.batchRepository = batchRepository;
        this.observationRepository = observationRepository;
    }

    @Transactional
    public IngestObservationsBatchResponse ingestBatch(
            ConnectorPrincipal principal,
            IngestObservationsBatchRequest request
    ) {
        if (request.observations().size() > MAX_BATCH_OBSERVATIONS) {
            throw new IllegalArgumentException(
                    "Observation batch exceeds maximum size of " + MAX_BATCH_OBSERVATIONS);
        }

        String idempotencyKey = request.idempotencyKey().trim();
        Optional<DiscoveryIngestionBatch> existing = batchRepository
                .findByTenantIdAndIdempotencyKey(principal.tenantId(), idempotencyKey);
        if (existing.isPresent()) {
            DiscoveryIngestionBatch replay = existing.get();
            return new IngestObservationsBatchResponse(
                    PcpServerContracts.VERSION,
                    replay.getId(),
                    replay.getDiscoveryId(),
                    replay.getIdempotencyKey(),
                    true,
                    replay.getAcceptedCount(),
                    replay.getDeduplicatedCount(),
                    replay.getRejectedCount(),
                    replay.getDiagnosticSummary(),
                    replay.getCreatedAt()
            );
        }

        Connector connector = connectorRepository.findById(principal.connectorId())
                .orElseThrow(() -> new SecurityException("Authenticated connector not found"));

        ObservationSource source = parseEnum(ObservationSource.class, request.sourceType(), "sourceType");
        if (!"FULL".equals(request.discoveryMode()) && !"INCREMENTAL".equals(request.discoveryMode())) {
            throw new IllegalArgumentException("Unsupported discoveryMode: " + request.discoveryMode());
        }

        UUID batchId = UUID.randomUUID();
        int accepted = 0;
        int deduplicated = 0;
        List<TopologyObservation> toPersist = new ArrayList<>();

        for (ObservationItemDto item : request.observations()) {
            ComponentType componentType = parseEnum(
                    ComponentType.class, item.resourceType(), "resourceType");
            ComponentLifecycleState state = parseEnum(
                    ComponentLifecycleState.class, item.observedLifecycleState(), "observedLifecycleState");
            String provenance = item.provenance() == null ? "DIRECTLY_OBSERVED" : item.provenance().trim();
            if (!ALLOWED_PROVENANCE.contains(provenance)) {
                throw new IllegalArgumentException("Unsupported provenance: " + provenance);
            }
            if (item.confidence().compareTo(BigDecimal.ZERO) < 0
                    || item.confidence().compareTo(BigDecimal.ONE) > 0) {
                throw new IllegalArgumentException("confidence must be between 0.0 and 1.0");
            }

            String fingerprint = computeDeduplicationFingerprint(
                    item.resourceIdentifier(), item.sourceFingerprint(), item.observedAt());
            boolean alreadySeen = observationRepository
                    .existsByTenantIdAndEnvironmentIdAndObservationSourceAndResourceIdentifierAndObservationFingerprint(
                            principal.tenantId(),
                            principal.environmentId(),
                            source,
                            item.resourceIdentifier().trim(),
                            fingerprint
                    );
            if (alreadySeen) {
                deduplicated++;
                continue;
            }

            toPersist.add(new TopologyObservation(
                    UUID.randomUUID(),
                    connector.getTenant(),
                    connector.getEnvironment(),
                    request.discoveryId(),
                    batchId,
                    item.resourceIdentifier().trim(),
                    componentType,
                    source,
                    state,
                    item.confidence(),
                    item.observedAt(),
                    item.sourceFingerprint(),
                    fingerprint,
                    provenance,
                    item.displayName(),
                    item.provider(),
                    item.region(),
                    item.availabilityZone(),
                    TopologyMetadataSanitizer.sanitize(item.labels(), "labels"),
                    TopologyMetadataSanitizer.sanitize(item.metadata(), "metadata")
            ));
            accepted++;
        }

        String summary = "Accepted " + accepted + ", deduplicated " + deduplicated
                + " observations for source " + source;
        DiscoveryIngestionBatch batch = new DiscoveryIngestionBatch(
                batchId,
                connector.getTenant(),
                connector.getEnvironment(),
                connector,
                request.discoveryId(),
                idempotencyKey,
                source,
                request.discoveryMode(),
                request.observations().size(),
                accepted,
                deduplicated,
                0,
                "ACCEPTED",
                summary
        );
        batchRepository.save(batch);
        if (!toPersist.isEmpty()) {
            observationRepository.saveAll(toPersist);
        }

        return new IngestObservationsBatchResponse(
                PcpServerContracts.VERSION,
                batchId,
                request.discoveryId(),
                idempotencyKey,
                false,
                accepted,
                deduplicated,
                0,
                summary,
                Instant.now()
        );
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> enumType, String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        try {
            return Enum.valueOf(enumType, value.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid " + field + ": " + value);
        }
    }

    private static String computeDeduplicationFingerprint(
            String resourceIdentifier,
            String sourceFingerprint,
            Instant observedAt
    ) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(resourceIdentifier.trim().getBytes(StandardCharsets.UTF_8));
            md.update((byte) '|');
            String basis = (sourceFingerprint != null && !sourceFingerprint.isBlank())
                    ? sourceFingerprint.trim()
                    : observedAt.toString();
            md.update(basis.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
