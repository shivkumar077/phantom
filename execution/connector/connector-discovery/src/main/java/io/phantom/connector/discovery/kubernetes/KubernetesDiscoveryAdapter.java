package io.phantom.connector.discovery.kubernetes;

import io.fabric8.kubernetes.api.model.Container;
import io.fabric8.kubernetes.api.model.HasMetadata;
import io.fabric8.kubernetes.api.model.KubernetesResourceList;
import io.fabric8.kubernetes.api.model.ListOptions;
import io.fabric8.kubernetes.api.model.ListOptionsBuilder;
import io.fabric8.kubernetes.api.model.Namespace;
import io.fabric8.kubernetes.api.model.Node;
import io.fabric8.kubernetes.api.model.NodeCondition;
import io.fabric8.kubernetes.api.model.ObjectMeta;
import io.fabric8.kubernetes.api.model.OwnerReference;
import io.fabric8.kubernetes.api.model.PersistentVolume;
import io.fabric8.kubernetes.api.model.PersistentVolumeClaim;
import io.fabric8.kubernetes.api.model.Pod;
import io.fabric8.kubernetes.api.model.Service;
import io.fabric8.kubernetes.api.model.ServicePort;
import io.fabric8.kubernetes.api.model.Volume;
import io.fabric8.kubernetes.api.model.apps.DaemonSet;
import io.fabric8.kubernetes.api.model.apps.Deployment;
import io.fabric8.kubernetes.api.model.apps.ReplicaSet;
import io.fabric8.kubernetes.api.model.apps.StatefulSet;
import io.fabric8.kubernetes.api.model.networking.v1.HTTPIngressPath;
import io.fabric8.kubernetes.api.model.networking.v1.Ingress;
import io.fabric8.kubernetes.api.model.networking.v1.IngressRule;
import io.fabric8.kubernetes.api.model.networking.v1.NetworkPolicy;
import io.fabric8.kubernetes.api.model.storage.StorageClass;
import io.fabric8.kubernetes.client.Config;
import io.fabric8.kubernetes.client.ConfigBuilder;
import io.fabric8.kubernetes.client.KubernetesClient;
import io.fabric8.kubernetes.client.KubernetesClientBuilder;
import io.fabric8.kubernetes.client.KubernetesClientException;
import io.fabric8.kubernetes.client.VersionInfo;
import io.phantom.connector.discovery.DiscoveryAdapter;
import io.phantom.connector.discovery.DiscoveryContext;
import io.phantom.connector.discovery.DiscoverySource;
import io.phantom.connector.discovery.NormalizedObservation;
import io.phantom.connector.discovery.ObservationMetadataFilter;
import io.phantom.connector.discovery.ObservationProvenance;
import io.phantom.connector.discovery.PartialDiscoveryException;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Read-only Kubernetes infrastructure discovery adapter using Fabric8 KubernetesClient.
 * Never reads Secrets, ConfigMap payloads, Pod environment-variable values, or executes
 * commands inside containers.
 */
public final class KubernetesDiscoveryAdapter implements DiscoveryAdapter {

    private static final BigDecimal DIRECT_CONFIDENCE = new BigDecimal("1.0000");
    private static final BigDecimal CONFIG_REL_CONFIDENCE = new BigDecimal("0.9800");
    private static final Set<String> ALLOWLISTED_ANNOTATIONS = Set.of(
            "kubernetes.io/ingress.class",
            "app.kubernetes.io/part-of",
            "app.kubernetes.io/component",
            "app.kubernetes.io/version"
    );

    private final KubernetesDiscoveryConfig config;
    private final Supplier<KubernetesClient> clientSupplier;
    private final Clock clock;

    public KubernetesDiscoveryAdapter(KubernetesDiscoveryConfig config) {
        this(config, () -> buildClient(config), Clock.systemUTC());
    }

    public KubernetesDiscoveryAdapter(
            KubernetesDiscoveryConfig config,
            Supplier<KubernetesClient> clientSupplier,
            Clock clock
    ) {
        this.config = Objects.requireNonNull(config, "config must not be null");
        this.clientSupplier = Objects.requireNonNull(clientSupplier, "clientSupplier must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public DiscoverySource supportedSource() {
        return DiscoverySource.KUBERNETES;
    }

    @Override
    public void validateConfiguration(DiscoveryContext context) {
        Objects.requireNonNull(context, "context must not be null");
        if (!config.enabled()) {
            throw new IllegalStateException("Kubernetes discovery is disabled in local connector configuration");
        }
        if (config.kubeconfigPath() != null && !Files.isReadable(config.kubeconfigPath())) {
            throw new IllegalStateException(
                    "Configured kubeconfig path is not readable: " + config.kubeconfigPath().getFileName());
        }
    }

    @Override
    public List<NormalizedObservation> discover(DiscoveryContext context) {
        validateConfiguration(context);
        context.checkActive(Instant.now(clock));

        try (KubernetesClient client = clientSupplier.get()) {
            Instant observedAt = Instant.now(clock);
            List<NormalizedObservation> observations = Collections.synchronizedList(new ArrayList<>());
            List<String> resourceErrors = Collections.synchronizedList(new ArrayList<>());
            AtomicInteger resourceCounter = new AtomicInteger(0);

            String clusterId = resolveClusterIdentity(client, context, observedAt, observations, resourceErrors);
            if (clusterId == null) {
                throw new IllegalStateException("Unable to verify Kubernetes cluster identity");
            }

            List<Node> nodes = new ArrayList<>();
            List<Namespace> namespaces = new ArrayList<>();
            List<Deployment> deployments = new ArrayList<>();
            List<StatefulSet> statefulSets = new ArrayList<>();
            List<DaemonSet> daemonSets = new ArrayList<>();
            List<ReplicaSet> replicaSets = new ArrayList<>();
            List<Pod> pods = new ArrayList<>();
            List<Service> services = new ArrayList<>();
            List<Ingress> ingresses = new ArrayList<>();
            List<NetworkPolicy> networkPolicies = new ArrayList<>();
            List<PersistentVolumeClaim> pvcs = new ArrayList<>();
            List<PersistentVolume> pvs = new ArrayList<>();
            List<StorageClass> storageClasses = new ArrayList<>();

            ExecutorService pool = Executors.newFixedThreadPool(config.concurrencyLimit());
            Semaphore gate = new Semaphore(config.concurrencyLimit());
            try {
                List<Callable<Void>> tasks = List.of(
                        boundedTask(gate, context, "Node", resourceErrors, () ->
                                nodes.addAll(listClusterResources(
                                        client, context, "Node",
                                        opts -> client.nodes().list(opts), resourceCounter))),
                        boundedTask(gate, context, "Namespace", resourceErrors, () ->
                                namespaces.addAll(listNamespaces(client, context, resourceCounter))),
                        boundedTask(gate, context, "Deployment", resourceErrors, () ->
                                deployments.addAll(listNamespacedOrAllowed(
                                        client, context, "Deployment",
                                        ns -> opts -> client.apps().deployments().inNamespace(ns).list(opts),
                                        opts -> client.apps().deployments().inAnyNamespace().list(opts),
                                        resourceCounter))),
                        boundedTask(gate, context, "StatefulSet", resourceErrors, () ->
                                statefulSets.addAll(listNamespacedOrAllowed(
                                        client, context, "StatefulSet",
                                        ns -> opts -> client.apps().statefulSets().inNamespace(ns).list(opts),
                                        opts -> client.apps().statefulSets().inAnyNamespace().list(opts),
                                        resourceCounter))),
                        boundedTask(gate, context, "DaemonSet", resourceErrors, () ->
                                daemonSets.addAll(listNamespacedOrAllowed(
                                        client, context, "DaemonSet",
                                        ns -> opts -> client.apps().daemonSets().inNamespace(ns).list(opts),
                                        opts -> client.apps().daemonSets().inAnyNamespace().list(opts),
                                        resourceCounter))),
                        boundedTask(gate, context, "ReplicaSet", resourceErrors, () ->
                                replicaSets.addAll(listNamespacedOrAllowed(
                                        client, context, "ReplicaSet",
                                        ns -> opts -> client.apps().replicaSets().inNamespace(ns).list(opts),
                                        opts -> client.apps().replicaSets().inAnyNamespace().list(opts),
                                        resourceCounter))),
                        boundedTask(gate, context, "Pod", resourceErrors, () ->
                                pods.addAll(listNamespacedOrAllowed(
                                        client, context, "Pod",
                                        ns -> opts -> client.pods().inNamespace(ns).list(opts),
                                        opts -> client.pods().inAnyNamespace().list(opts),
                                        resourceCounter))),
                        boundedTask(gate, context, "Service", resourceErrors, () ->
                                services.addAll(listNamespacedOrAllowed(
                                        client, context, "Service",
                                        ns -> opts -> client.services().inNamespace(ns).list(opts),
                                        opts -> client.services().inAnyNamespace().list(opts),
                                        resourceCounter))),
                        boundedTask(gate, context, "Ingress", resourceErrors, () ->
                                ingresses.addAll(listNamespacedOrAllowed(
                                        client, context, "Ingress",
                                        ns -> opts -> client.network().v1().ingresses().inNamespace(ns).list(opts),
                                        opts -> client.network().v1().ingresses().inAnyNamespace().list(opts),
                                        resourceCounter))),
                        boundedTask(gate, context, "NetworkPolicy", resourceErrors, () ->
                                networkPolicies.addAll(listNamespacedOrAllowed(
                                        client, context, "NetworkPolicy",
                                        ns -> opts -> client.network().v1().networkPolicies().inNamespace(ns).list(opts),
                                        opts -> client.network().v1().networkPolicies().inAnyNamespace().list(opts),
                                        resourceCounter))),
                        boundedTask(gate, context, "PersistentVolumeClaim", resourceErrors, () ->
                                pvcs.addAll(listNamespacedOrAllowed(
                                        client, context, "PersistentVolumeClaim",
                                        ns -> opts -> client.persistentVolumeClaims().inNamespace(ns).list(opts),
                                        opts -> client.persistentVolumeClaims().inAnyNamespace().list(opts),
                                        resourceCounter))),
                        boundedTask(gate, context, "PersistentVolume", resourceErrors, () ->
                                pvs.addAll(listClusterResources(
                                        client, context, "PersistentVolume",
                                        opts -> client.persistentVolumes().list(opts), resourceCounter))),
                        boundedTask(gate, context, "StorageClass", resourceErrors, () ->
                                storageClasses.addAll(listClusterResources(
                                        client, context, "StorageClass",
                                        opts -> client.storage().v1().storageClasses().list(opts), resourceCounter)))
                );

                List<Future<Void>> futures = pool.invokeAll(tasks);
                for (Future<Void> future : futures) {
                    try {
                        future.get();
                    } catch (ExecutionException ex) {
                        Throwable cause = ex.getCause();
                        if (cause instanceof DiscoveryContext.DiscoveryCancelledException cancelled) {
                            throw cancelled;
                        }
                        if (cause instanceof DiscoveryContext.DiscoveryTimeoutException timedOut) {
                            throw timedOut;
                        }
                        resourceErrors.add(ObservationMetadataFilter.sanitizeDiagnostic(cause.getMessage()));
                    }
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new DiscoveryContext.DiscoveryCancelledException("Kubernetes discovery interrupted");
            } finally {
                pool.shutdownNow();
            }

            normalizeNodes(clusterId, context.discoveryId(), observedAt, nodes, observations);
            normalizeNamespaces(clusterId, context.discoveryId(), observedAt, namespaces, observations);
            normalizeDeployments(clusterId, context.discoveryId(), observedAt, deployments, observations);
            normalizeStatefulSets(clusterId, context.discoveryId(), observedAt, statefulSets, observations);
            normalizeDaemonSets(clusterId, context.discoveryId(), observedAt, daemonSets, observations);
            normalizeReplicaSets(clusterId, context.discoveryId(), observedAt, replicaSets, observations);
            normalizePods(clusterId, context.discoveryId(), observedAt, pods, observations);
            normalizeServices(clusterId, context.discoveryId(), observedAt, services, pods, observations);
            normalizeIngresses(clusterId, context.discoveryId(), observedAt, ingresses, observations);
            normalizeNetworkPolicies(clusterId, context.discoveryId(), observedAt, networkPolicies, observations);
            normalizePvcs(clusterId, context.discoveryId(), observedAt, pvcs, observations);
            normalizePvs(clusterId, context.discoveryId(), observedAt, pvs, observations);
            normalizeStorageClasses(clusterId, context.discoveryId(), observedAt, storageClasses, observations);

            if (!resourceErrors.isEmpty()) {
                String summary = "Partial Kubernetes discovery (" + resourceErrors.size() + " errors): "
                        + String.join("; ", resourceErrors.stream().limit(5).toList());
                throw new PartialDiscoveryException(summary, observations, resourceErrors.size());
            }
            return List.copyOf(observations);
        }
    }

    private String resolveClusterIdentity(
            KubernetesClient client,
            DiscoveryContext context,
            Instant observedAt,
            List<NormalizedObservation> observations,
            List<String> resourceErrors
    ) {
        try {
            Namespace kubeSystem = executeWithRetry(context, () -> client.namespaces().withName("kube-system").get());
            String clusterUid = (kubeSystem != null && kubeSystem.getMetadata() != null
                    && kubeSystem.getMetadata().getUid() != null)
                    ? kubeSystem.getMetadata().getUid()
                    : "env-" + context.environmentId();

            VersionInfo version = executeWithRetry(context, client::getKubernetesVersion);
            Map<String, String> meta = new LinkedHashMap<>();
            meta.put("k8s.clusterUid", clusterUid);
            if (version != null) {
                if (version.getGitVersion() != null) {
                    meta.put("k8s.gitVersion", version.getGitVersion());
                }
                if (version.getPlatform() != null) {
                    meta.put("k8s.platform", version.getPlatform());
                }
            }

            observations.add(new NormalizedObservation(
                    "k8s://" + clusterUid + "/core/Cluster/" + clusterUid,
                    "KUBERNETES_CLUSTER",
                    "k8s-cluster-" + clusterUid,
                    "KUBERNETES",
                    null,
                    null,
                    "ACTIVE",
                    Map.of(),
                    meta,
                    observedAt,
                    clusterUid,
                    ObservationProvenance.DIRECTLY_OBSERVED,
                    DIRECT_CONFIDENCE,
                    context.discoveryId(),
                    null
            ));
            return clusterUid;
        } catch (KubernetesClientException ex) {
            resourceErrors.add("Cluster identity check failed: HTTP " + ex.getCode());
            return "env-" + context.environmentId();
        }
    }

    private Callable<Void> boundedTask(
            Semaphore gate,
            DiscoveryContext context,
            String resourceKind,
            List<String> resourceErrors,
            Runnable task
    ) {
        return () -> {
            gate.acquire();
            try {
                context.checkActive(Instant.now(clock));
                task.run();
            } catch (KubernetesClientException ex) {
                if (ex.getCode() == 403 || ex.getCode() == 404) {
                    resourceErrors.add(resourceKind + " inaccessible (HTTP " + ex.getCode() + ")");
                } else {
                    resourceErrors.add(resourceKind + " failed (HTTP " + ex.getCode() + ")");
                }
            } finally {
                gate.release();
            }
            return null;
        };
    }

    private List<Namespace> listNamespaces(
            KubernetesClient client,
            DiscoveryContext context,
            AtomicInteger counter
    ) {
        List<Namespace> all = listClusterResources(
                client, context, "Namespace", opts -> client.namespaces().list(opts), counter);
        if (config.namespaceAllowlist().isEmpty()) {
            return all;
        }
        return all.stream()
                .filter(ns -> ns.getMetadata() != null
                        && config.namespaceAllowlist().contains(ns.getMetadata().getName()))
                .toList();
    }

    private <T extends HasMetadata, L extends KubernetesResourceList<T>> List<T> listNamespacedOrAllowed(
            KubernetesClient client,
            DiscoveryContext context,
            String kind,
            Function<String, Function<ListOptions, L>> perNamespaceFetcher,
            Function<ListOptions, L> clusterWideFetcher,
            AtomicInteger counter
    ) {
        if (config.namespaceAllowlist().isEmpty()) {
            return listClusterResources(client, context, kind, clusterWideFetcher, counter);
        }
        List<T> result = new ArrayList<>();
        for (String ns : config.namespaceAllowlist()) {
            result.addAll(listClusterResources(client, context, kind, perNamespaceFetcher.apply(ns), counter));
        }
        return result;
    }

    private <T extends HasMetadata, L extends KubernetesResourceList<T>> List<T> listClusterResources(
            KubernetesClient client,
            DiscoveryContext context,
            String kind,
            Function<ListOptions, L> pageFetcher,
            AtomicInteger counter
    ) {
        List<T> collected = new ArrayList<>();
        String continueToken = null;
        do {
            context.checkActive(Instant.now(clock));
            final String token = continueToken;
            L page = executeWithRetry(context, () -> {
                ListOptionsBuilder builder = new ListOptionsBuilder().withLimit((long) config.pageSize());
                if (token != null) {
                    builder.withContinue(token);
                }
                return pageFetcher.apply(builder.build());
            });
            if (page == null || page.getItems() == null) {
                break;
            }
            for (T item : page.getItems()) {
                if (counter.incrementAndGet() > config.maxResources()) {
                    return collected;
                }
                collected.add(item);
            }
            continueToken = page.getMetadata() != null ? page.getMetadata().getContinue() : null;
        } while (continueToken != null && !continueToken.isBlank());
        return collected;
    }

    private <R> R executeWithRetry(DiscoveryContext context, Supplier<R> action) {
        int attempt = 0;
        while (true) {
            context.checkActive(Instant.now(clock));
            try {
                return action.get();
            } catch (KubernetesClientException ex) {
                int code = ex.getCode();
                boolean retryable = code == 429 || code >= 500 || code == 0;
                if (!retryable || attempt >= config.maxRetries()) {
                    throw ex;
                }
            }
            long backoffMs = config.initialBackoff().toMillis() * (1L << Math.min(attempt, 4));
            if (backoffMs > 0) {
                try {
                    Thread.sleep(backoffMs);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new DiscoveryContext.DiscoveryCancelledException("Retry backoff interrupted");
                }
            }
            attempt++;
        }
    }

    private void normalizeNodes(
            String clusterId, UUID discoveryId, Instant observedAt,
            List<Node> nodes, List<NormalizedObservation> out
    ) {
        for (Node node : nodes) {
            ObjectMeta meta = node.getMetadata();
            if (meta == null) {
                continue;
            }
            Map<String, String> labels = safeLabels(meta);
            String region = firstNonBlank(
                    labels.get("topology.kubernetes.io/region"),
                    labels.get("failure-domain.beta.kubernetes.io/region"));
            String zone = firstNonBlank(
                    labels.get("topology.kubernetes.io/zone"),
                    labels.get("failure-domain.beta.kubernetes.io/zone"));

            String state = "UNKNOWN";
            if (node.getStatus() != null && node.getStatus().getConditions() != null) {
                for (NodeCondition cond : node.getStatus().getConditions()) {
                    if ("Ready".equals(cond.getType())) {
                        state = "True".equalsIgnoreCase(cond.getStatus()) ? "ACTIVE" : "DEGRADED";
                        break;
                    }
                }
            }

            Map<String, String> md = baseMetadata("core", "Node", meta);
            if (node.getStatus() != null && node.getStatus().getNodeInfo() != null) {
                putIfNotBlank(md, "k8s.kubeletVersion", node.getStatus().getNodeInfo().getKubeletVersion());
            }
            out.add(new NormalizedObservation(
                    clusterScopedId(clusterId, "core", "Node", meta.getName()),
                    "KUBERNETES_NODE",
                    meta.getName(),
                    "KUBERNETES",
                    region,
                    zone,
                    state,
                    labels,
                    md,
                    observedAt,
                    fingerprint(meta),
                    ObservationProvenance.DIRECTLY_OBSERVED,
                    DIRECT_CONFIDENCE,
                    discoveryId,
                    null
            ));
        }
    }

    private void normalizeNamespaces(
            String clusterId, UUID discoveryId, Instant observedAt,
            List<Namespace> namespaces, List<NormalizedObservation> out
    ) {
        for (Namespace ns : namespaces) {
            ObjectMeta meta = ns.getMetadata();
            if (meta == null) {
                continue;
            }
            String phase = ns.getStatus() != null ? ns.getStatus().getPhase() : null;
            String state = "Active".equalsIgnoreCase(phase) ? "ACTIVE" : "INACTIVE";
            out.add(new NormalizedObservation(
                    clusterScopedId(clusterId, "core", "Namespace", meta.getName()),
                    "APPLICATION",
                    meta.getName(),
                    "KUBERNETES",
                    null,
                    null,
                    state,
                    safeLabels(meta),
                    baseMetadata("core", "Namespace", meta),
                    observedAt,
                    fingerprint(meta),
                    ObservationProvenance.DIRECTLY_OBSERVED,
                    DIRECT_CONFIDENCE,
                    discoveryId,
                    null
            ));
        }
    }

    private void normalizeDeployments(
            String clusterId, UUID discoveryId, Instant observedAt,
            List<Deployment> deployments, List<NormalizedObservation> out
    ) {
        for (Deployment dep : deployments) {
            ObjectMeta meta = dep.getMetadata();
            if (meta == null) {
                continue;
            }
            int desired = dep.getSpec() != null && dep.getSpec().getReplicas() != null
                    ? dep.getSpec().getReplicas() : 1;
            int ready = dep.getStatus() != null && dep.getStatus().getReadyReplicas() != null
                    ? dep.getStatus().getReadyReplicas() : 0;
            String state = ready >= desired ? "ACTIVE" : (ready > 0 ? "DEGRADED" : "INACTIVE");

            Map<String, String> md = baseMetadata("apps", "Deployment", meta);
            md.put("k8s.replicas", String.valueOf(desired));
            md.put("k8s.readyReplicas", String.valueOf(ready));
            out.add(new NormalizedObservation(
                    namespacedId(clusterId, "apps", "Deployment", meta.getNamespace(), meta.getName()),
                    "MICROSERVICE",
                    meta.getName(),
                    "KUBERNETES",
                    null,
                    null,
                    state,
                    safeLabels(meta),
                    md,
                    observedAt,
                    fingerprint(meta),
                    ObservationProvenance.DIRECTLY_OBSERVED,
                    DIRECT_CONFIDENCE,
                    discoveryId,
                    null
            ));
        }
    }

    private void normalizeStatefulSets(
            String clusterId, UUID discoveryId, Instant observedAt,
            List<StatefulSet> sets, List<NormalizedObservation> out
    ) {
        for (StatefulSet ss : sets) {
            ObjectMeta meta = ss.getMetadata();
            if (meta == null) {
                continue;
            }
            int desired = ss.getSpec() != null && ss.getSpec().getReplicas() != null
                    ? ss.getSpec().getReplicas() : 1;
            int ready = ss.getStatus() != null && ss.getStatus().getReadyReplicas() != null
                    ? ss.getStatus().getReadyReplicas() : 0;
            String state = ready >= desired ? "ACTIVE" : (ready > 0 ? "DEGRADED" : "INACTIVE");

            Map<String, String> md = baseMetadata("apps", "StatefulSet", meta);
            md.put("k8s.replicas", String.valueOf(desired));
            md.put("k8s.readyReplicas", String.valueOf(ready));
            if (ss.getSpec() != null) {
                putIfNotBlank(md, "k8s.serviceName", ss.getSpec().getServiceName());
            }
            out.add(new NormalizedObservation(
                    namespacedId(clusterId, "apps", "StatefulSet", meta.getNamespace(), meta.getName()),
                    "MICROSERVICE",
                    meta.getName(),
                    "KUBERNETES",
                    null,
                    null,
                    state,
                    safeLabels(meta),
                    md,
                    observedAt,
                    fingerprint(meta),
                    ObservationProvenance.DIRECTLY_OBSERVED,
                    DIRECT_CONFIDENCE,
                    discoveryId,
                    null
            ));
        }
    }

    private void normalizeDaemonSets(
            String clusterId, UUID discoveryId, Instant observedAt,
            List<DaemonSet> sets, List<NormalizedObservation> out
    ) {
        for (DaemonSet ds : sets) {
            ObjectMeta meta = ds.getMetadata();
            if (meta == null) {
                continue;
            }
            int desired = ds.getStatus() != null && ds.getStatus().getDesiredNumberScheduled() != null
                    ? ds.getStatus().getDesiredNumberScheduled() : 0;
            int ready = ds.getStatus() != null && ds.getStatus().getNumberReady() != null
                    ? ds.getStatus().getNumberReady() : 0;
            String state = ready >= desired ? "ACTIVE" : "DEGRADED";

            Map<String, String> md = baseMetadata("apps", "DaemonSet", meta);
            md.put("k8s.desiredScheduled", String.valueOf(desired));
            md.put("k8s.numberReady", String.valueOf(ready));
            out.add(new NormalizedObservation(
                    namespacedId(clusterId, "apps", "DaemonSet", meta.getNamespace(), meta.getName()),
                    "MICROSERVICE",
                    meta.getName(),
                    "KUBERNETES",
                    null,
                    null,
                    state,
                    safeLabels(meta),
                    md,
                    observedAt,
                    fingerprint(meta),
                    ObservationProvenance.DIRECTLY_OBSERVED,
                    DIRECT_CONFIDENCE,
                    discoveryId,
                    null
            ));
        }
    }

    private void normalizeReplicaSets(
            String clusterId, UUID discoveryId, Instant observedAt,
            List<ReplicaSet> replicaSets, List<NormalizedObservation> out
    ) {
        for (ReplicaSet rs : replicaSets) {
            ObjectMeta meta = rs.getMetadata();
            if (meta == null) {
                continue;
            }
            String rsId = namespacedId(clusterId, "apps", "ReplicaSet", meta.getNamespace(), meta.getName());
            int desired = rs.getSpec() != null && rs.getSpec().getReplicas() != null
                    ? rs.getSpec().getReplicas() : 0;
            int ready = rs.getStatus() != null && rs.getStatus().getReadyReplicas() != null
                    ? rs.getStatus().getReadyReplicas() : 0;
            String state = desired == 0 ? "INACTIVE" : (ready >= desired ? "ACTIVE" : "DEGRADED");

            Map<String, String> md = baseMetadata("apps", "ReplicaSet", meta);
            md.put("k8s.replicas", String.valueOf(desired));
            md.put("k8s.readyReplicas", String.valueOf(ready));
            out.add(new NormalizedObservation(
                    rsId,
                    "MICROSERVICE",
                    meta.getName(),
                    "KUBERNETES",
                    null,
                    null,
                    state,
                    safeLabels(meta),
                    md,
                    observedAt,
                    fingerprint(meta),
                    ObservationProvenance.DIRECTLY_OBSERVED,
                    DIRECT_CONFIDENCE,
                    discoveryId,
                    null
            ));

            if (meta.getOwnerReferences() != null) {
                for (OwnerReference owner : meta.getOwnerReferences()) {
                    if ("Deployment".equals(owner.getKind())) {
                        String depId = namespacedId(
                                clusterId, "apps", "Deployment", meta.getNamespace(), owner.getName());
                        out.add(relationshipObservation(
                                discoveryId, observedAt, depId, rsId, "OWNS", fingerprint(meta)));
                    }
                }
            }
        }
    }

    private void normalizePods(
            String clusterId, UUID discoveryId, Instant observedAt,
            List<Pod> pods, List<NormalizedObservation> out
    ) {
        for (Pod pod : pods) {
            ObjectMeta meta = pod.getMetadata();
            if (meta == null) {
                continue;
            }
            String podId = namespacedId(clusterId, "core", "Pod", meta.getNamespace(), meta.getName());
            String phase = pod.getStatus() != null ? pod.getStatus().getPhase() : "Unknown";
            String state = switch (phase == null ? "" : phase) {
                case "Running", "Succeeded" -> "ACTIVE";
                case "Pending" -> "DEGRADED";
                case "Failed" -> "INACTIVE";
                default -> "UNKNOWN";
            };

            Map<String, String> md = baseMetadata("core", "Pod", meta);
            putIfNotBlank(md, "k8s.phase", phase);
            if (pod.getSpec() != null) {
                putIfNotBlank(md, "k8s.nodeName", pod.getSpec().getNodeName());
                if (pod.getSpec().getContainers() != null) {
                    String images = pod.getSpec().getContainers().stream()
                            .map(Container::getImage)
                            .filter(Objects::nonNull)
                            .collect(Collectors.joining(","));
                    putIfNotBlank(md, "k8s.containerImages", images);
                }
            }

            out.add(new NormalizedObservation(
                    podId,
                    "CONTAINER",
                    meta.getName(),
                    "KUBERNETES",
                    null,
                    null,
                    state,
                    safeLabels(meta),
                    md,
                    observedAt,
                    fingerprint(meta),
                    ObservationProvenance.DIRECTLY_OBSERVED,
                    DIRECT_CONFIDENCE,
                    discoveryId,
                    null
            ));

            // Pod -> Node relationship
            if (pod.getSpec() != null && pod.getSpec().getNodeName() != null
                    && !pod.getSpec().getNodeName().isBlank()) {
                String nodeId = clusterScopedId(clusterId, "core", "Node", pod.getSpec().getNodeName());
                out.add(relationshipObservation(
                        discoveryId, observedAt, podId, nodeId, "HOSTED_ON", fingerprint(meta)));
            }

            // OwnerReference -> Pod relationships (ReplicaSet, StatefulSet, DaemonSet)
            if (meta.getOwnerReferences() != null) {
                for (OwnerReference owner : meta.getOwnerReferences()) {
                    if ("ReplicaSet".equals(owner.getKind())
                            || "StatefulSet".equals(owner.getKind())
                            || "DaemonSet".equals(owner.getKind())) {
                        String ownerId = namespacedId(
                                clusterId, "apps", owner.getKind(), meta.getNamespace(), owner.getName());
                        out.add(relationshipObservation(
                                discoveryId, observedAt, ownerId, podId, "OWNS", fingerprint(meta)));
                    }
                }
            }

            // Pod -> PVC relationships (no Secret volumes!)
            if (pod.getSpec() != null && pod.getSpec().getVolumes() != null) {
                for (Volume vol : pod.getSpec().getVolumes()) {
                    if (vol.getPersistentVolumeClaim() != null
                            && vol.getPersistentVolumeClaim().getClaimName() != null) {
                        String pvcId = namespacedId(
                                clusterId, "core", "PersistentVolumeClaim",
                                meta.getNamespace(), vol.getPersistentVolumeClaim().getClaimName());
                        out.add(relationshipObservation(
                                discoveryId, observedAt, podId, pvcId, "STORES_IN", fingerprint(meta)));
                    }
                }
            }
        }
    }

    private void normalizeServices(
            String clusterId, UUID discoveryId, Instant observedAt,
            List<Service> services, List<Pod> pods, List<NormalizedObservation> out
    ) {
        for (Service svc : services) {
            ObjectMeta meta = svc.getMetadata();
            if (meta == null) {
                continue;
            }
            String svcId = namespacedId(clusterId, "core", "Service", meta.getNamespace(), meta.getName());
            Map<String, String> md = baseMetadata("core", "Service", meta);
            if (svc.getSpec() != null) {
                putIfNotBlank(md, "k8s.serviceType", svc.getSpec().getType());
                if (svc.getSpec().getPorts() != null) {
                    String ports = svc.getSpec().getPorts().stream()
                            .map(ServicePort::getPort)
                            .filter(Objects::nonNull)
                            .map(String::valueOf)
                            .collect(Collectors.joining(","));
                    putIfNotBlank(md, "k8s.ports", ports);
                }
            }

            out.add(new NormalizedObservation(
                    svcId,
                    "NETWORK",
                    meta.getName(),
                    "KUBERNETES",
                    null,
                    null,
                    "ACTIVE",
                    safeLabels(meta),
                    md,
                    observedAt,
                    fingerprint(meta),
                    ObservationProvenance.DIRECTLY_OBSERVED,
                    DIRECT_CONFIDENCE,
                    discoveryId,
                    null
            ));

            // Service -> Pod selector matching in the same namespace
            Map<String, String> selector = svc.getSpec() != null ? svc.getSpec().getSelector() : null;
            if (selector != null && !selector.isEmpty()) {
                for (Pod pod : pods) {
                    ObjectMeta podMeta = pod.getMetadata();
                    if (podMeta == null || !Objects.equals(meta.getNamespace(), podMeta.getNamespace())) {
                        continue;
                    }
                    Map<String, String> podLabels = podMeta.getLabels();
                    if (podLabels != null && podLabels.entrySet().containsAll(selector.entrySet())) {
                        String podId = namespacedId(
                                clusterId, "core", "Pod", podMeta.getNamespace(), podMeta.getName());
                        out.add(relationshipObservation(
                                discoveryId, observedAt, svcId, podId, "ROUTES_TO", fingerprint(meta)));
                    }
                }
            }
        }
    }

    private void normalizeIngresses(
            String clusterId, UUID discoveryId, Instant observedAt,
            List<Ingress> ingresses, List<NormalizedObservation> out
    ) {
        for (Ingress ing : ingresses) {
            ObjectMeta meta = ing.getMetadata();
            if (meta == null) {
                continue;
            }
            String ingId = namespacedId(clusterId, "networking.k8s.io", "Ingress", meta.getNamespace(), meta.getName());
            Map<String, String> md = baseMetadata("networking.k8s.io", "Ingress", meta);
            if (ing.getSpec() != null) {
                putIfNotBlank(md, "k8s.ingressClass", ing.getSpec().getIngressClassName());
            }
            out.add(new NormalizedObservation(
                    ingId,
                    "LOAD_BALANCER",
                    meta.getName(),
                    "KUBERNETES",
                    null,
                    null,
                    "ACTIVE",
                    safeLabels(meta),
                    md,
                    observedAt,
                    fingerprint(meta),
                    ObservationProvenance.DIRECTLY_OBSERVED,
                    DIRECT_CONFIDENCE,
                    discoveryId,
                    null
            ));

            if (ing.getSpec() != null && ing.getSpec().getRules() != null) {
                for (IngressRule rule : ing.getSpec().getRules()) {
                    if (rule.getHttp() != null && rule.getHttp().getPaths() != null) {
                        for (HTTPIngressPath path : rule.getHttp().getPaths()) {
                            if (path.getBackend() != null && path.getBackend().getService() != null) {
                                String svcName = path.getBackend().getService().getName();
                                if (svcName != null && !svcName.isBlank()) {
                                    String svcId = namespacedId(
                                            clusterId, "core", "Service", meta.getNamespace(), svcName);
                                    out.add(relationshipObservation(
                                            discoveryId, observedAt, ingId, svcId, "ROUTES_TO", fingerprint(meta)));
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private void normalizeNetworkPolicies(
            String clusterId, UUID discoveryId, Instant observedAt,
            List<NetworkPolicy> policies, List<NormalizedObservation> out
    ) {
        for (NetworkPolicy np : policies) {
            ObjectMeta meta = np.getMetadata();
            if (meta == null) {
                continue;
            }
            Map<String, String> md = baseMetadata("networking.k8s.io", "NetworkPolicy", meta);
            if (np.getSpec() != null && np.getSpec().getPolicyTypes() != null) {
                putIfNotBlank(md, "k8s.policyTypes", String.join(",", np.getSpec().getPolicyTypes()));
            }
            out.add(new NormalizedObservation(
                    namespacedId(clusterId, "networking.k8s.io", "NetworkPolicy", meta.getNamespace(), meta.getName()),
                    "NETWORK",
                    meta.getName(),
                    "KUBERNETES",
                    null,
                    null,
                    "ACTIVE",
                    safeLabels(meta),
                    md,
                    observedAt,
                    fingerprint(meta),
                    ObservationProvenance.DIRECTLY_OBSERVED,
                    DIRECT_CONFIDENCE,
                    discoveryId,
                    null
            ));
        }
    }

    private void normalizePvcs(
            String clusterId, UUID discoveryId, Instant observedAt,
            List<PersistentVolumeClaim> pvcs, List<NormalizedObservation> out
    ) {
        for (PersistentVolumeClaim pvc : pvcs) {
            ObjectMeta meta = pvc.getMetadata();
            if (meta == null) {
                continue;
            }
            String pvcId = namespacedId(clusterId, "core", "PersistentVolumeClaim", meta.getNamespace(), meta.getName());
            String phase = pvc.getStatus() != null ? pvc.getStatus().getPhase() : null;
            String state = "Bound".equalsIgnoreCase(phase) ? "ACTIVE" : "DEGRADED";
            Map<String, String> md = baseMetadata("core", "PersistentVolumeClaim", meta);
            putIfNotBlank(md, "k8s.phase", phase);
            if (pvc.getSpec() != null) {
                putIfNotBlank(md, "k8s.storageClass", pvc.getSpec().getStorageClassName());
                putIfNotBlank(md, "k8s.volumeName", pvc.getSpec().getVolumeName());
                if (pvc.getSpec().getVolumeName() != null && !pvc.getSpec().getVolumeName().isBlank()) {
                    String pvId = clusterScopedId(
                            clusterId, "core", "PersistentVolume", pvc.getSpec().getVolumeName());
                    out.add(relationshipObservation(
                            discoveryId, observedAt, pvcId, pvId, "BACKED_BY", fingerprint(meta)));
                }
            }
            out.add(new NormalizedObservation(
                    pvcId,
                    "STORAGE",
                    meta.getName(),
                    "KUBERNETES",
                    null,
                    null,
                    state,
                    safeLabels(meta),
                    md,
                    observedAt,
                    fingerprint(meta),
                    ObservationProvenance.DIRECTLY_OBSERVED,
                    DIRECT_CONFIDENCE,
                    discoveryId,
                    null
            ));
        }
    }

    private void normalizePvs(
            String clusterId, UUID discoveryId, Instant observedAt,
            List<PersistentVolume> pvs, List<NormalizedObservation> out
    ) {
        for (PersistentVolume pv : pvs) {
            ObjectMeta meta = pv.getMetadata();
            if (meta == null) {
                continue;
            }
            String pvId = clusterScopedId(clusterId, "core", "PersistentVolume", meta.getName());
            String phase = pv.getStatus() != null ? pv.getStatus().getPhase() : null;
            String state = "Bound".equalsIgnoreCase(phase) || "Available".equalsIgnoreCase(phase)
                    ? "ACTIVE" : "DEGRADED";
            Map<String, String> md = baseMetadata("core", "PersistentVolume", meta);
            putIfNotBlank(md, "k8s.phase", phase);
            if (pv.getSpec() != null && pv.getSpec().getStorageClassName() != null
                    && !pv.getSpec().getStorageClassName().isBlank()) {
                putIfNotBlank(md, "k8s.storageClass", pv.getSpec().getStorageClassName());
                String scId = clusterScopedId(
                        clusterId, "storage.k8s.io", "StorageClass", pv.getSpec().getStorageClassName());
                out.add(relationshipObservation(
                        discoveryId, observedAt, pvId, scId, "BACKED_BY", fingerprint(meta)));
            }
            out.add(new NormalizedObservation(
                    pvId,
                    "STORAGE",
                    meta.getName(),
                    "KUBERNETES",
                    null,
                    null,
                    state,
                    safeLabels(meta),
                    md,
                    observedAt,
                    fingerprint(meta),
                    ObservationProvenance.DIRECTLY_OBSERVED,
                    DIRECT_CONFIDENCE,
                    discoveryId,
                    null
            ));
        }
    }

    private void normalizeStorageClasses(
            String clusterId, UUID discoveryId, Instant observedAt,
            List<StorageClass> storageClasses, List<NormalizedObservation> out
    ) {
        for (StorageClass sc : storageClasses) {
            ObjectMeta meta = sc.getMetadata();
            if (meta == null) {
                continue;
            }
            Map<String, String> md = baseMetadata("storage.k8s.io", "StorageClass", meta);
            putIfNotBlank(md, "k8s.provisioner", sc.getProvisioner());
            putIfNotBlank(md, "k8s.reclaimPolicy", sc.getReclaimPolicy());
            putIfNotBlank(md, "k8s.volumeBindingMode", sc.getVolumeBindingMode());
            out.add(new NormalizedObservation(
                    clusterScopedId(clusterId, "storage.k8s.io", "StorageClass", meta.getName()),
                    "STORAGE",
                    meta.getName(),
                    "KUBERNETES",
                    null,
                    null,
                    "ACTIVE",
                    safeLabels(meta),
                    md,
                    observedAt,
                    fingerprint(meta),
                    ObservationProvenance.DIRECTLY_OBSERVED,
                    DIRECT_CONFIDENCE,
                    discoveryId,
                    null
            ));
        }
    }

    private static NormalizedObservation relationshipObservation(
            UUID discoveryId,
            Instant observedAt,
            String sourceId,
            String targetId,
            String relType,
            String sourceFp
    ) {
        Map<String, String> md = new LinkedHashMap<>();
        md.put("rel.type", relType);
        md.put("rel.source", sourceId);
        md.put("rel.target", targetId);
        return new NormalizedObservation(
                sourceId + "->" + relType + "->" + targetId,
                "UNKNOWN",
                relType + ":" + sourceId,
                "KUBERNETES",
                null,
                null,
                "ACTIVE",
                Map.of(),
                md,
                observedAt,
                sourceFp,
                ObservationProvenance.EXPLICIT_CONFIG_RELATIONSHIP,
                CONFIG_REL_CONFIDENCE,
                discoveryId,
                null
        );
    }

    private static Map<String, String> baseMetadata(String group, String kind, ObjectMeta meta) {
        Map<String, String> md = new LinkedHashMap<>();
        md.put("k8s.group", group);
        md.put("k8s.kind", kind);
        putIfNotBlank(md, "k8s.uid", meta.getUid());
        putIfNotBlank(md, "k8s.resourceVersion", meta.getResourceVersion());
        putIfNotBlank(md, "k8s.namespace", meta.getNamespace());
        if (meta.getAnnotations() != null) {
            for (String key : ALLOWLISTED_ANNOTATIONS) {
                putIfNotBlank(md, "ann." + key, meta.getAnnotations().get(key));
            }
        }
        return md;
    }

    private static Map<String, String> safeLabels(ObjectMeta meta) {
        return ObservationMetadataFilter.filterSensitiveEntries(meta.getLabels(), "labels");
    }

    private static String clusterScopedId(String clusterId, String group, String kind, String name) {
        return "k8s://" + clusterId + "/" + group + "/" + kind + "/" + name;
    }

    private static String namespacedId(String clusterId, String group, String kind, String ns, String name) {
        return "k8s://" + clusterId + "/" + group + "/" + kind + "/" + (ns == null ? "default" : ns) + "/" + name;
    }

    private static String fingerprint(ObjectMeta meta) {
        String uid = meta.getUid() != null ? meta.getUid() : meta.getName();
        String rv = meta.getResourceVersion() != null ? meta.getResourceVersion() : "0";
        return uid + ":" + rv;
    }

    private static void putIfNotBlank(Map<String, String> map, String key, String value) {
        if (value != null && !value.isBlank()) {
            map.put(key, value.trim());
        }
    }

    private static String firstNonBlank(String a, String b) {
        return (a != null && !a.isBlank()) ? a : b;
    }

    private static KubernetesClient buildClient(KubernetesDiscoveryConfig cfg) {
        Config base;
        try {
            if (cfg.kubeconfigPath() != null) {
                base = Config.fromKubeconfig(Files.readString(cfg.kubeconfigPath()));
            } else {
                base = Config.autoConfigure(null);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load Kubernetes configuration", ex);
        }
        Config effective = new ConfigBuilder(base)
                .withRequestTimeout((int) cfg.apiRequestTimeout().toMillis())
                .build();
        return new KubernetesClientBuilder().withConfig(effective).build();
    }
}
