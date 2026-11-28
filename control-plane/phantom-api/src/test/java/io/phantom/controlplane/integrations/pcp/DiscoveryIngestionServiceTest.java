package io.phantom.controlplane.integrations.pcp;

import io.phantom.controlplane.domain.connector.Connector;
import io.phantom.controlplane.domain.connector.ConnectorRepository;
import io.phantom.controlplane.domain.connector.ConnectorStatus;
import io.phantom.controlplane.domain.environment.EnvironmentStatus;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import io.phantom.controlplane.domain.topology.DiscoveryIngestionBatch;
import io.phantom.controlplane.domain.topology.DiscoveryIngestionBatchRepository;
import io.phantom.controlplane.domain.topology.ObservationSource;
import io.phantom.controlplane.domain.topology.TopologyObservationRepository;
import io.phantom.controlplane.integrations.pcp.security.ConnectorPrincipal;
import io.phantom.controlplane.integrations.pcp.service.DiscoveryIngestionService;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts.IngestObservationsBatchRequest;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts.IngestObservationsBatchResponse;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts.ObservationItemDto;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts.RequestMetadata;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DiscoveryIngestionServiceTest {

    @Mock
    private ConnectorRepository connectorRepository;
    @Mock
    private DiscoveryIngestionBatchRepository batchRepository;
    @Mock
    private TopologyObservationRepository observationRepository;

    private DiscoveryIngestionService service;
    private Connector connector;
    private ConnectorPrincipal principal;

    @BeforeEach
    void setUp() {
        service = new DiscoveryIngestionService(connectorRepository, batchRepository, observationRepository);
        Tenant tenant = new Tenant(UUID.randomUUID(), "Acme", "acme", TenantStatus.ACTIVE);
        Project project = new Project(UUID.randomUUID(), tenant, "Core", "core", null);
        ExecutionEnvironment env = new ExecutionEnvironment(
                UUID.randomUUID(), tenant, project, "prod", EnvironmentType.PRODUCTION, EnvironmentStatus.ACTIVE);
        connector = new Connector(UUID.randomUUID(), tenant, project, env, ConnectorStatus.ACTIVE);
        principal = new ConnectorPrincipal(connector.getId(), tenant.getId(), env.getId(), "fp-1");
    }

    @Test
    void ingestsAndDeduplicatesObservationsTransactionally() {
        UUID discoveryId = UUID.randomUUID();
        IngestObservationsBatchRequest req = new IngestObservationsBatchRequest(
                meta(principal),
                discoveryId,
                discoveryId + ":batch:0",
                "KUBERNETES",
                "FULL",
                List.of(
                        obsItem("k8s://prod/api", "MICROSERVICE", "rv:1", Map.of("ns", "prod")),
                        obsItem("k8s://prod/cache", "CACHE", "rv:2", Map.of())
                )
        );

        when(batchRepository.findByTenantIdAndIdempotencyKey(principal.tenantId(), req.idempotencyKey()))
                .thenReturn(Optional.empty());
        when(connectorRepository.findById(principal.connectorId())).thenReturn(Optional.of(connector));
        when(observationRepository.existsByTenantIdAndEnvironmentIdAndObservationSourceAndResourceIdentifierAndObservationFingerprint(
                any(), any(), any(), any(), any()))
                .thenReturn(false, true);
        when(batchRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(observationRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        IngestObservationsBatchResponse resp = service.ingestBatch(principal, req);

        assertThat(resp.idempotentReplay()).isFalse();
        assertThat(resp.acceptedCount()).isEqualTo(1);
        assertThat(resp.deduplicatedCount()).isEqualTo(1);
        verify(observationRepository).saveAll(anyList());
    }

    @Test
    void returnsIdempotentReplayWithoutDuplicateWrites() {
        UUID discoveryId = UUID.randomUUID();
        String key = discoveryId + ":batch:0";
        DiscoveryIngestionBatch existing = new DiscoveryIngestionBatch(
                UUID.randomUUID(), connector.getTenant(), connector.getEnvironment(), connector,
                discoveryId, key, ObservationSource.KUBERNETES, "FULL",
                2, 2, 0, 0, "ACCEPTED", "Accepted 2");

        when(batchRepository.findByTenantIdAndIdempotencyKey(principal.tenantId(), key))
                .thenReturn(Optional.of(existing));

        IngestObservationsBatchResponse resp = service.ingestBatch(
                principal,
                new IngestObservationsBatchRequest(
                        meta(principal), discoveryId, key, "KUBERNETES", "FULL", List.of()));

        assertThat(resp.idempotentReplay()).isTrue();
        assertThat(resp.batchId()).isEqualTo(existing.getId());
        verify(observationRepository, never()).saveAll(anyList());
    }

    @Test
    void rejectsOversizedBatchAndSensitiveMetadata() {
        UUID discoveryId = UUID.randomUUID();
        List<ObservationItemDto> oversized = IntStream.range(0, DiscoveryIngestionService.MAX_BATCH_OBSERVATIONS + 1)
                .mapToObj(i -> obsItem("res-" + i, "MICROSERVICE", "v1", Map.of()))
                .toList();

        assertThatThrownBy(() -> service.ingestBatch(
                principal,
                new IngestObservationsBatchRequest(
                        meta(principal), discoveryId, "key-oversized", "KUBERNETES", "FULL", oversized)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("exceeds maximum size");

        when(batchRepository.findByTenantIdAndIdempotencyKey(principal.tenantId(), "key-secret"))
                .thenReturn(Optional.empty());
        when(connectorRepository.findById(principal.connectorId())).thenReturn(Optional.of(connector));

        assertThatThrownBy(() -> service.ingestBatch(
                principal,
                new IngestObservationsBatchRequest(
                        meta(principal),
                        discoveryId,
                        "key-secret",
                        "KUBERNETES",
                        "FULL",
                        List.of(obsItem("res-bad", "DATABASE", "v1", Map.of("dsn", "jdbc:postgresql://host/db"))))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("secret-hygiene");
    }

    private static RequestMetadata meta(ConnectorPrincipal p) {
        return new RequestMetadata(
                "pcp/v1", UUID.randomUUID(), p.connectorId(), p.tenantId(), p.environmentId(),
                Instant.now(), "corr-1");
    }

    private static ObservationItemDto obsItem(
            String id,
            String type,
            String fp,
            Map<String, String> metadata
    ) {
        return new ObservationItemDto(
                id, type, id, "KUBERNETES", "us-east-1", null, "ACTIVE",
                Map.of(), metadata, Instant.now(), fp, "DIRECTLY_OBSERVED",
                new BigDecimal("0.9500"), UUID.randomUUID());
    }
}
