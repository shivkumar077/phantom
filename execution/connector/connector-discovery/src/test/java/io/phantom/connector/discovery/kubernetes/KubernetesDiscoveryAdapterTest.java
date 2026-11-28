package io.phantom.connector.discovery.kubernetes;

import io.fabric8.kubernetes.api.model.ContainerBuilder;
import io.fabric8.kubernetes.api.model.EnvVarBuilder;
import io.fabric8.kubernetes.api.model.ListMetaBuilder;
import io.fabric8.kubernetes.api.model.Namespace;
import io.fabric8.kubernetes.api.model.NamespaceBuilder;
import io.fabric8.kubernetes.api.model.NamespaceListBuilder;
import io.fabric8.kubernetes.api.model.NodeBuilder;
import io.fabric8.kubernetes.api.model.NodeConditionBuilder;
import io.fabric8.kubernetes.api.model.NodeListBuilder;
import io.fabric8.kubernetes.api.model.OwnerReferenceBuilder;
import io.fabric8.kubernetes.api.model.PersistentVolumeBuilder;
import io.fabric8.kubernetes.api.model.PersistentVolumeClaimBuilder;
import io.fabric8.kubernetes.api.model.PersistentVolumeClaimListBuilder;
import io.fabric8.kubernetes.api.model.PersistentVolumeClaimVolumeSourceBuilder;
import io.fabric8.kubernetes.api.model.PersistentVolumeListBuilder;
import io.fabric8.kubernetes.api.model.Pod;
import io.fabric8.kubernetes.api.model.PodBuilder;
import io.fabric8.kubernetes.api.model.PodListBuilder;
import io.fabric8.kubernetes.api.model.ServiceBuilder;
import io.fabric8.kubernetes.api.model.ServiceListBuilder;
import io.fabric8.kubernetes.api.model.ServicePortBuilder;
import io.fabric8.kubernetes.api.model.VolumeBuilder;
import io.fabric8.kubernetes.api.model.apps.DaemonSetBuilder;
import io.fabric8.kubernetes.api.model.apps.DaemonSetListBuilder;
import io.fabric8.kubernetes.api.model.apps.DeploymentBuilder;
import io.fabric8.kubernetes.api.model.apps.DeploymentListBuilder;
import io.fabric8.kubernetes.api.model.apps.ReplicaSetBuilder;
import io.fabric8.kubernetes.api.model.apps.ReplicaSetListBuilder;
import io.fabric8.kubernetes.api.model.apps.StatefulSetBuilder;
import io.fabric8.kubernetes.api.model.apps.StatefulSetListBuilder;
import io.fabric8.kubernetes.api.model.networking.v1.HTTPIngressPathBuilder;
import io.fabric8.kubernetes.api.model.networking.v1.HTTPIngressRuleValueBuilder;
import io.fabric8.kubernetes.api.model.networking.v1.IngressBackendBuilder;
import io.fabric8.kubernetes.api.model.networking.v1.IngressBuilder;
import io.fabric8.kubernetes.api.model.networking.v1.IngressListBuilder;
import io.fabric8.kubernetes.api.model.networking.v1.IngressRuleBuilder;
import io.fabric8.kubernetes.api.model.networking.v1.IngressServiceBackendBuilder;
import io.fabric8.kubernetes.api.model.networking.v1.NetworkPolicyBuilder;
import io.fabric8.kubernetes.api.model.networking.v1.NetworkPolicyListBuilder;
import io.fabric8.kubernetes.api.model.storage.StorageClassBuilder;
import io.fabric8.kubernetes.api.model.storage.StorageClassListBuilder;
import io.fabric8.kubernetes.client.VersionInfo;
import io.fabric8.kubernetes.client.server.mock.KubernetesMockServer;
import io.phantom.connector.discovery.DiscoveryAdapterRegistry;
import io.phantom.connector.discovery.DiscoveryContext;
import io.phantom.connector.discovery.DiscoveryMode;
import io.phantom.connector.discovery.DiscoveryResult;
import io.phantom.connector.discovery.DiscoveryScheduler;
import io.phantom.connector.discovery.DiscoverySource;
import io.phantom.connector.discovery.DiscoveryStatus;
import io.phantom.connector.discovery.NormalizedObservation;
import io.phantom.connector.discovery.ObservationProvenance;
import io.phantom.connector.protocol.ControlPlaneClient;
import io.phantom.connector.protocol.EnrollContracts;
import io.phantom.connector.protocol.HeartbeatContracts;
import io.phantom.connector.protocol.JobContracts;
import io.phantom.connector.protocol.ObservationIngestionContracts.IngestObservationsBatchRequest;
import io.phantom.connector.protocol.ObservationIngestionContracts.IngestObservationsBatchResponse;
import io.phantom.connector.protocol.PcpProtocol;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class KubernetesDiscoveryAdapterTest {

    @Test
    void discoversFullClusterNormalizeResourcesExtractsRelationshipsAndSubmitsViaPcp() throws Exception {
        KubernetesMockServer server = new KubernetesMockServer();
        server.init();
        try {
            Namespace kubeSystem = new NamespaceBuilder()
                    .withNewMetadata().withName("kube-system").withUid("cluster-uid-123").withResourceVersion("1").endMetadata()
                    .withNewStatus().withPhase("Active").endStatus()
                    .build();

            server.expect().get().withPath("/api/v1/namespaces/kube-system").andReturn(200, kubeSystem).always();
            server.expect().get().withPath("/version").andReturn(200, new VersionInfo.Builder()
                    .withGitVersion("v1.30.2").withPlatform("linux/amd64").build()).always();

            server.expect().get().withPath("/api/v1/nodes?limit=200").andReturn(200, new NodeListBuilder()
                    .withItems(new NodeBuilder()
                            .withNewMetadata()
                            .withName("node-1").withUid("n-1").withResourceVersion("10")
                            .withLabels(Map.of(
                                    "topology.kubernetes.io/region", "us-east-1",
                                    "topology.kubernetes.io/zone", "us-east-1a",
                                    "api_key", "should-be-dropped"))
                            .endMetadata()
                            .withNewStatus()
                            .withConditions(new NodeConditionBuilder().withType("Ready").withStatus("True").build())
                            .withNewNodeInfo().withKubeletVersion("v1.30.2").endNodeInfo()
                            .endStatus()
                            .build())
                    .build()).always();

            server.expect().get().withPath("/api/v1/namespaces?limit=200").andReturn(200, new NamespaceListBuilder()
                    .withItems(kubeSystem, new NamespaceBuilder()
                            .withNewMetadata().withName("payments").withUid("ns-pay").withResourceVersion("2").endMetadata()
                            .withNewStatus().withPhase("Active").endStatus()
                            .build())
                    .build()).always();

            server.expect().get().withPath("/apis/apps/v1/deployments?limit=200").andReturn(200, new DeploymentListBuilder()
                    .withItems(new DeploymentBuilder()
                            .withNewMetadata().withName("checkout").withNamespace("payments")
                            .withUid("dep-1").withResourceVersion("20")
                            .withAnnotations(Map.of(
                                    "app.kubernetes.io/version", "2.1.0",
                                    "secret-annotation", "do-not-leak"))
                            .endMetadata()
                            .withNewSpec().withReplicas(2).endSpec()
                            .withNewStatus().withReadyReplicas(2).endStatus()
                            .build())
                    .build()).always();

            server.expect().get().withPath("/apis/apps/v1/statefulsets?limit=200").andReturn(200, new StatefulSetListBuilder()
                    .withItems(new StatefulSetBuilder()
                            .withNewMetadata().withName("ledger-db").withNamespace("payments")
                            .withUid("ss-1").withResourceVersion("21").endMetadata()
                            .withNewSpec().withReplicas(1).withServiceName("ledger-svc").endSpec()
                            .withNewStatus().withReadyReplicas(1).endStatus()
                            .build())
                    .build()).always();

            server.expect().get().withPath("/apis/apps/v1/daemonsets?limit=200").andReturn(200, new DaemonSetListBuilder()
                    .withItems(new DaemonSetBuilder()
                            .withNewMetadata().withName("node-exporter").withNamespace("kube-system")
                            .withUid("ds-1").withResourceVersion("22").endMetadata()
                            .withNewStatus().withDesiredNumberScheduled(1).withNumberReady(1).endStatus()
                            .build())
                    .build()).always();

            server.expect().get().withPath("/apis/apps/v1/replicasets?limit=200").andReturn(200, new ReplicaSetListBuilder()
                    .withItems(new ReplicaSetBuilder()
                            .withNewMetadata().withName("checkout-rs").withNamespace("payments")
                            .withUid("rs-1").withResourceVersion("23")
                            .withOwnerReferences(new OwnerReferenceBuilder()
                                    .withKind("Deployment").withName("checkout").build())
                            .endMetadata()
                            .withNewSpec().withReplicas(2).endSpec()
                            .withNewStatus().withReadyReplicas(2).endStatus()
                            .build())
                    .build()).always();

            Pod pod = new PodBuilder()
                    .withNewMetadata().withName("checkout-pod-1").withNamespace("payments")
                    .withUid("pod-1").withResourceVersion("30")
                    .withLabels(Map.of("app", "checkout"))
                    .withOwnerReferences(new OwnerReferenceBuilder()
                            .withKind("ReplicaSet").withName("checkout-rs").build())
                    .endMetadata()
                    .withNewSpec()
                    .withNodeName("node-1")
                    .withContainers(new ContainerBuilder()
                            .withName("app")
                            .withImage("ghcr.io/acme/checkout:2.1.0")
                            .withEnv(new EnvVarBuilder().withName("DB_PASSWORD").withValue("TOP_SECRET_VALUE").build())
                            .build())
                    .withVolumes(new VolumeBuilder()
                            .withName("data")
                            .withPersistentVolumeClaim(new PersistentVolumeClaimVolumeSourceBuilder()
                                    .withClaimName("checkout-pvc").build())
                            .build())
                    .endSpec()
                    .withNewStatus().withPhase("Running").endStatus()
                    .build();

            server.expect().get().withPath("/api/v1/pods?limit=200").andReturn(200, new PodListBuilder()
                    .withItems(pod).build()).always();

            server.expect().get().withPath("/api/v1/services?limit=200").andReturn(200, new ServiceListBuilder()
                    .withItems(new ServiceBuilder()
                            .withNewMetadata().withName("checkout-svc").withNamespace("payments")
                            .withUid("svc-1").withResourceVersion("40").endMetadata()
                            .withNewSpec().withType("ClusterIP")
                            .withSelector(Map.of("app", "checkout"))
                            .withPorts(new ServicePortBuilder().withPort(8080).build())
                            .endSpec()
                            .build())
                    .build()).always();

            server.expect().get().withPath("/apis/networking.k8s.io/v1/ingresses?limit=200").andReturn(200, new IngressListBuilder()
                    .withItems(new IngressBuilder()
                            .withNewMetadata().withName("checkout-ing").withNamespace("payments")
                            .withUid("ing-1").withResourceVersion("41").endMetadata()
                            .withNewSpec().withIngressClassName("nginx")
                            .withRules(new IngressRuleBuilder()
                                    .withHttp(new HTTPIngressRuleValueBuilder()
                                            .withPaths(new HTTPIngressPathBuilder()
                                                    .withBackend(new IngressBackendBuilder()
                                                            .withService(new IngressServiceBackendBuilder()
                                                                    .withName("checkout-svc").build())
                                                            .build())
                                                    .build())
                                            .build())
                                    .build())
                            .endSpec()
                            .build())
                    .build()).always();

            server.expect().get().withPath("/apis/networking.k8s.io/v1/networkpolicies?limit=200")
                    .andReturn(200, new NetworkPolicyListBuilder()
                            .withItems(new NetworkPolicyBuilder()
                                    .withNewMetadata().withName("deny-all").withNamespace("payments")
                                    .withUid("np-1").withResourceVersion("42").endMetadata()
                                    .withNewSpec().withPolicyTypes("Ingress").endSpec()
                                    .build())
                            .build()).always();

            server.expect().get().withPath("/api/v1/persistentvolumeclaims?limit=200")
                    .andReturn(200, new PersistentVolumeClaimListBuilder()
                            .withItems(new PersistentVolumeClaimBuilder()
                                    .withNewMetadata().withName("checkout-pvc").withNamespace("payments")
                                    .withUid("pvc-1").withResourceVersion("50").endMetadata()
                                    .withNewSpec().withVolumeName("pv-1").withStorageClassName("gp3").endSpec()
                                    .withNewStatus().withPhase("Bound").endStatus()
                                    .build())
                            .build()).always();

            server.expect().get().withPath("/api/v1/persistentvolumes?limit=200")
                    .andReturn(200, new PersistentVolumeListBuilder()
                            .withItems(new PersistentVolumeBuilder()
                                    .withNewMetadata().withName("pv-1")
                                    .withUid("pv-uid-1").withResourceVersion("51").endMetadata()
                                    .withNewSpec().withStorageClassName("gp3").endSpec()
                                    .withNewStatus().withPhase("Bound").endStatus()
                                    .build())
                            .build()).always();

            server.expect().get().withPath("/apis/storage.k8s.io/v1/storageclasses?limit=200")
                    .andReturn(200, new StorageClassListBuilder()
                            .withItems(new StorageClassBuilder()
                                    .withNewMetadata().withName("gp3")
                                    .withUid("sc-1").withResourceVersion("52").endMetadata()
                                    .withProvisioner("ebs.csi.aws.com")
                                    .build())
                            .build()).always();

            KubernetesDiscoveryConfig cfg = new KubernetesDiscoveryConfig(
                    true, null, Set.of(), Duration.ofSeconds(30), Duration.ofSeconds(5),
                    5000, 10, 4, 2, Duration.ofMillis(5), 200);
            KubernetesDiscoveryAdapter adapter = new KubernetesDiscoveryAdapter(
                    cfg, server::createClient, Clock.systemUTC());
            DiscoveryAdapterRegistry registry = new DiscoveryAdapterRegistry(List.of(adapter));

            List<IngestObservationsBatchRequest> batches = new ArrayList<>();
            try (DiscoveryScheduler scheduler = new DiscoveryScheduler(
                    registry, new RecordingControlPlaneClient(batches), 1, Duration.ofMillis(5), 10, Clock.systemUTC())) {
                DiscoveryContext ctx = new DiscoveryContext(
                        UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                        UUID.randomUUID(), UUID.randomUUID(),
                        DiscoverySource.KUBERNETES, DiscoveryMode.FULL,
                        Instant.now().plusSeconds(30), Map.of());

                DiscoveryResult result = scheduler.runDiscovery(ctx);

                assertThat(result.status()).isEqualTo(DiscoveryStatus.COMPLETE);
                assertThat(result.errorCount()).isZero();
                assertThat(batches).isNotEmpty();

                // Verify Pod env var secret never appears anywhere in observations
                String allMetadataText = result.observations().stream()
                        .map(o -> o.sanitizedMetadata().toString() + o.sanitizedLabels().toString())
                        .reduce("", String::concat);
                assertThat(allMetadataText).doesNotContain("TOP_SECRET_VALUE");
                assertThat(allMetadataText).doesNotContain("should-be-dropped");
                assertThat(allMetadataText).doesNotContain("do-not-leak");

                // Verify explicit relationships extracted
                List<String> relKeys = result.observations().stream()
                        .filter(o -> o.provenance() == ObservationProvenance.EXPLICIT_CONFIG_RELATIONSHIP)
                        .map(NormalizedObservation::resourceIdentifier)
                        .toList();
                assertThat(relKeys).anyMatch(k -> k.contains("->OWNS->") && k.contains("ReplicaSet/payments/checkout-rs"));
                assertThat(relKeys).anyMatch(k -> k.contains("->HOSTED_ON->") && k.contains("Node/node-1"));
                assertThat(relKeys).anyMatch(k -> k.contains("->ROUTES_TO->") && k.contains("Pod/payments/checkout-pod-1"));
                assertThat(relKeys).anyMatch(k -> k.contains("->ROUTES_TO->") && k.contains("Service/payments/checkout-svc"));
                assertThat(relKeys).anyMatch(k -> k.contains("->STORES_IN->") && k.contains("PersistentVolumeClaim/payments/checkout-pvc"));
                assertThat(relKeys).anyMatch(k -> k.contains("->BACKED_BY->") && k.contains("PersistentVolume/pv-1"));
                assertThat(relKeys).anyMatch(k -> k.contains("->BACKED_BY->") && k.contains("StorageClass/gp3"));
            }
        } finally {
            server.destroy();
        }
    }

    @Test
    void handlesPaginationRetriesAndPartialResultsOnForbiddenResources() {
        KubernetesMockServer server = new KubernetesMockServer();
        server.init();
        try {
            Namespace kubeSystem = new NamespaceBuilder()
                    .withNewMetadata().withName("kube-system").withUid("cluster-pag").withResourceVersion("1").endMetadata()
                    .withNewStatus().withPhase("Active").endStatus()
                    .build();

            server.expect().get().withPath("/api/v1/namespaces/kube-system").andReturn(200, kubeSystem).always();
            server.expect().get().withPath("/version").andReturn(200, new VersionInfo.Builder()
                    .withGitVersion("v1.30.2").build()).always();

            // Retry once on 429 for nodes
            server.expect().get().withPath("/api/v1/nodes?limit=1").andReturn(429, "rate limited").once();
            server.expect().get().withPath("/api/v1/nodes?limit=1").andReturn(200, new NodeListBuilder().build()).always();
            server.expect().get().withPath("/api/v1/namespaces?limit=1").andReturn(200, new NamespaceListBuilder().build()).always();
            server.expect().get().withPath("/apis/apps/v1/deployments?limit=1").andReturn(200, new DeploymentListBuilder().build()).always();
            server.expect().get().withPath("/apis/apps/v1/statefulsets?limit=1").andReturn(200, new StatefulSetListBuilder().build()).always();
            server.expect().get().withPath("/apis/apps/v1/daemonsets?limit=1").andReturn(200, new DaemonSetListBuilder().build()).always();
            server.expect().get().withPath("/apis/apps/v1/replicasets?limit=1").andReturn(200, new ReplicaSetListBuilder().build()).always();

            // Paginated pods across 2 pages
            server.expect().get().withPath("/api/v1/pods?limit=1").andReturn(200, new PodListBuilder()
                    .withMetadata(new ListMetaBuilder().withContinue("page-2").build())
                    .withItems(new PodBuilder().withNewMetadata().withName("p1").withNamespace("default").withUid("p1").endMetadata().build())
                    .build()).once();
            server.expect().get().withPath("/api/v1/pods?continue=page-2&limit=1").andReturn(200, new PodListBuilder()
                    .withItems(new PodBuilder().withNewMetadata().withName("p2").withNamespace("default").withUid("p2").endMetadata().build())
                    .build()).once();

            server.expect().get().withPath("/api/v1/services?limit=1").andReturn(200, new ServiceListBuilder().build()).always();
            server.expect().get().withPath("/apis/networking.k8s.io/v1/ingresses?limit=1").andReturn(200, new IngressListBuilder().build()).always();
            // Forbidden NetworkPolicies -> triggers PARTIAL without discarding Pods
            server.expect().get().withPath("/apis/networking.k8s.io/v1/networkpolicies?limit=1").andReturn(403, "forbidden").always();
            server.expect().get().withPath("/api/v1/persistentvolumeclaims?limit=1").andReturn(200, new PersistentVolumeClaimListBuilder().build()).always();
            server.expect().get().withPath("/api/v1/persistentvolumes?limit=1").andReturn(200, new PersistentVolumeListBuilder().build()).always();
            server.expect().get().withPath("/apis/storage.k8s.io/v1/storageclasses?limit=1").andReturn(200, new StorageClassListBuilder().build()).always();

            KubernetesDiscoveryConfig cfg = new KubernetesDiscoveryConfig(
                    true, null, Set.of(), Duration.ofSeconds(30), Duration.ofSeconds(5),
                    5000, 100, 1, 2, Duration.ofMillis(5), 1);
            KubernetesDiscoveryAdapter adapter = new KubernetesDiscoveryAdapter(
                    cfg, server::createClient, Clock.systemUTC());

            List<IngestObservationsBatchRequest> batches = new ArrayList<>();
            try (DiscoveryScheduler scheduler = new DiscoveryScheduler(
                    new DiscoveryAdapterRegistry(List.of(adapter)),
                    new RecordingControlPlaneClient(batches),
                    0, Duration.ZERO)) {
                DiscoveryContext ctx = new DiscoveryContext(
                        UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                        UUID.randomUUID(), UUID.randomUUID(),
                        DiscoverySource.KUBERNETES, DiscoveryMode.FULL,
                        Instant.now().plusSeconds(30), Map.of());

                DiscoveryResult result = scheduler.runDiscovery(ctx);

                assertThat(result.status()).isEqualTo(DiscoveryStatus.PARTIAL);
                assertThat(result.errorCount()).isEqualTo(1);
                assertThat(result.sanitizedDiagnosticSummary()).contains("NetworkPolicy inaccessible (HTTP 403)");
                assertThat(result.observations().stream().map(NormalizedObservation::displayName))
                        .contains("p1", "p2");
                assertThat(batches).hasSize(1);
            }
        } finally {
            server.destroy();
        }
    }

    @Test
    void verifiesLeastPrivilegeDiscoveryRbacManifestHasNoWriteOrSecretAccess() throws Exception {
        Path rbacPath = Path.of("..", "..", "..", "infrastructure", "kubernetes", "05-discovery-rbac.yaml")
                .normalize();
        if (!Files.exists(rbacPath)) {
            rbacPath = Path.of("infrastructure", "kubernetes", "05-discovery-rbac.yaml");
        }
        String yaml = Files.readAllLines(rbacPath).stream()
                .filter(line -> !line.stripLeading().startsWith("#"))
                .reduce("", (a, b) -> a + "\n" + b);

        assertThat(yaml).contains("kind: ClusterRole");
        assertThat(yaml).contains("verbs: [\"get\", \"list\"]");
        assertThat(yaml).doesNotContain("secrets");
        assertThat(yaml).doesNotContain("configmaps");
        assertThat(yaml).doesNotContain("pods/exec");
        assertThat(yaml).doesNotContain("pods/attach");
        assertThat(yaml).doesNotContain("pods/portforward");
        assertThat(yaml).doesNotContain("nodes/proxy");
        assertThat(yaml).doesNotContain("cluster-admin");
        assertThat(yaml).doesNotContain("\"create\"");
        assertThat(yaml).doesNotContain("\"update\"");
        assertThat(yaml).doesNotContain("\"patch\"");
        assertThat(yaml).doesNotContain("\"delete\"");
        assertThat(yaml).doesNotContain("\"*\"");
    }

    private record RecordingControlPlaneClient(List<IngestObservationsBatchRequest> batches)
            implements ControlPlaneClient {
        @Override
        public EnrollContracts.EnrollResponse enroll(EnrollContracts.EnrollRequest request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public HeartbeatContracts.HeartbeatResponse sendHeartbeat(HeartbeatContracts.HeartbeatRequest request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public JobContracts.PollJobsResponse pollJobs(JobContracts.PollJobsRequest request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public JobContracts.AckJobResponse acknowledgeJob(JobContracts.AckJobRequest request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public IngestObservationsBatchResponse ingestObservations(IngestObservationsBatchRequest request) {
            batches.add(request);
            return new IngestObservationsBatchResponse(
                    PcpProtocol.VERSION,
                    UUID.randomUUID(),
                    request.discoveryId(),
                    request.idempotencyKey(),
                    false,
                    request.observations().size(),
                    0,
                    0,
                    "OK",
                    Instant.now()
            );
        }
    }
}
