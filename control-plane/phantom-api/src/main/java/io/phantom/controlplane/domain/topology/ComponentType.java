package io.phantom.controlplane.domain.topology;

/**
 * Typed infrastructure component categories tracked in the Digital Twin topology.
 */
public enum ComponentType {
    APPLICATION,
    MICROSERVICE,
    API_GATEWAY,
    LOAD_BALANCER,
    DATABASE,
    CACHE,
    MESSAGE_BROKER,
    MESSAGE_QUEUE,
    CONTAINER,
    CONTAINER_CLUSTER,
    KUBERNETES_CLUSTER,
    KUBERNETES_NODE,
    STORAGE,
    NETWORK,
    DNS,
    EXTERNAL_API,
    EXTERNAL_SERVICE,
    COMPUTE_INSTANCE,
    UNKNOWN
}
