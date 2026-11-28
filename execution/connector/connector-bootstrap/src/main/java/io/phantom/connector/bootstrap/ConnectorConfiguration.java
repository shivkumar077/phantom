package io.phantom.connector.bootstrap;

import io.phantom.connector.discovery.DiscoveryAdapterRegistry;
import io.phantom.connector.discovery.DiscoveryScheduler;
import io.phantom.connector.discovery.kubernetes.KubernetesDiscoveryAdapter;
import io.phantom.connector.discovery.kubernetes.KubernetesDiscoveryConfig;
import io.phantom.connector.identity.CredentialStore;
import io.phantom.connector.identity.DevelopmentInMemoryCredentialStore;
import io.phantom.connector.identity.LocalKeyPairGenerator;
import io.phantom.connector.manifest.ConservativeManifestPolicyValidator;
import io.phantom.connector.manifest.ExecutionPolicy;
import io.phantom.connector.manifest.InMemoryReplayProtectionCache;
import io.phantom.connector.manifest.ManifestPolicyValidator;
import io.phantom.connector.manifest.ManifestVerifier;
import io.phantom.connector.manifest.ReplayProtectionCache;
import io.phantom.connector.orchestration.ConnectorLifecycleManager;
import io.phantom.connector.protocol.ControlPlaneClient;
import io.phantom.connector.protocol.HttpControlPlaneClient;
import io.phantom.connector.protocol.JavaHttpPcpTransport;
import io.phantom.connector.protocol.PcpTransport;
import io.phantom.connector.security.CanonicalJsonSerializer;
import io.phantom.connector.security.Ed25519SignatureVerifier;
import io.phantom.connector.security.InMemoryTrustedPublicKeyProvider;
import io.phantom.connector.security.TlsContextFactory;
import io.phantom.connector.security.TrustedPublicKeyProvider;
import io.phantom.connector.telemetry.HeartbeatPayloadBuilder;
import io.phantom.connector.telemetry.HeartbeatScheduler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.util.List;

/**
 * Spring configuration wiring the PHANTOM connector subsystems.
 */
@Configuration
public class ConnectorConfiguration {

    private static final Logger log = LoggerFactory.getLogger(ConnectorConfiguration.class);

    @Bean
    Clock utcClock() {
        return Clock.systemUTC();
    }

    @Bean
    LocalKeyPairGenerator localKeyPairGenerator() {
        return new LocalKeyPairGenerator();
    }

    @Bean
    CredentialStore credentialStore() {
        return new DevelopmentInMemoryCredentialStore();
    }

    @Bean
    CanonicalJsonSerializer canonicalJsonSerializer() {
        return new CanonicalJsonSerializer();
    }

    @Bean
    Ed25519SignatureVerifier ed25519SignatureVerifier() {
        return new Ed25519SignatureVerifier();
    }

    @Bean
    TrustedPublicKeyProvider trustedPublicKeyProvider() {
        return new InMemoryTrustedPublicKeyProvider();
    }

    @Bean
    ManifestPolicyValidator manifestPolicyValidator() {
        return new ConservativeManifestPolicyValidator(ExecutionPolicy.conservativeDefaults());
    }

    @Bean
    ReplayProtectionCache replayProtectionCache(Clock utcClock) {
        return new InMemoryReplayProtectionCache(utcClock);
    }

    @Bean
    ManifestVerifier manifestVerifier(
            CanonicalJsonSerializer canonicalJsonSerializer,
            Ed25519SignatureVerifier ed25519SignatureVerifier,
            TrustedPublicKeyProvider trustedPublicKeyProvider,
            ManifestPolicyValidator manifestPolicyValidator,
            ReplayProtectionCache replayProtectionCache,
            Clock utcClock
    ) {
        return new ManifestVerifier(
                canonicalJsonSerializer,
                ed25519SignatureVerifier,
                trustedPublicKeyProvider,
                manifestPolicyValidator,
                replayProtectionCache,
                utcClock
        );
    }

    @Bean
    PcpTransport pcpTransport(ConnectorProperties properties) {
        return new JavaHttpPcpTransport(
                TlsContextFactory.create(null, null, null),
                properties.connectTimeout(),
                properties.requestTimeout()
        );
    }

    @Bean
    ControlPlaneClient controlPlaneClient(ConnectorProperties properties, PcpTransport pcpTransport) {
        return new HttpControlPlaneClient(
                properties.controlPlaneUrl(),
                pcpTransport,
                properties.maxRetries(),
                properties.initialBackoff()
        );
    }

    @Bean
    ConnectorLifecycleManager connectorLifecycleManager() {
        return new ConnectorLifecycleManager();
    }

    @Bean
    HeartbeatPayloadBuilder heartbeatPayloadBuilder(ConnectorProperties properties) {
        return new HeartbeatPayloadBuilder(
                properties.connectorVersion(),
                List.of("PCP_V1", "MANIFEST_ED25519")
        );
    }

    @Bean
    HeartbeatScheduler heartbeatScheduler(
            ControlPlaneClient controlPlaneClient,
            ConnectorProperties properties
    ) {
        return new HeartbeatScheduler(controlPlaneClient, properties.heartbeatInterval());
    }

    @Bean
    KubernetesDiscoveryConfig kubernetesDiscoveryConfig(ConnectorProperties properties) {
        ConnectorProperties.KubernetesDiscoveryProperties k8s = properties.kubernetesDiscovery();
        KubernetesDiscoveryConfig cfg = new KubernetesDiscoveryConfig(
                k8s.enabled(),
                k8s.kubeconfigPath(),
                k8s.namespaceAllowlist(),
                k8s.discoveryTimeout(),
                k8s.apiRequestTimeout(),
                k8s.maxResources(),
                k8s.batchSize(),
                k8s.concurrencyLimit(),
                k8s.maxRetries(),
                k8s.initialBackoff(),
                k8s.pageSize()
        );
        if (!cfg.enabled()) {
            log.info("Kubernetes discovery is disabled (phantom.connector.kubernetes-discovery.enabled=false)");
        } else {
            log.info("Kubernetes discovery configured: {}", cfg);
        }
        return cfg;
    }

    @Bean
    KubernetesDiscoveryAdapter kubernetesDiscoveryAdapter(KubernetesDiscoveryConfig config) {
        return new KubernetesDiscoveryAdapter(config);
    }

    @Bean
    DiscoveryAdapterRegistry discoveryAdapterRegistry(KubernetesDiscoveryAdapter kubernetesDiscoveryAdapter) {
        return new DiscoveryAdapterRegistry(List.of(kubernetesDiscoveryAdapter));
    }

    @Bean(destroyMethod = "close")
    DiscoveryScheduler discoveryScheduler(
            DiscoveryAdapterRegistry registry,
            ControlPlaneClient controlPlaneClient,
            KubernetesDiscoveryConfig config,
            Clock utcClock
    ) {
        return new DiscoveryScheduler(
                registry,
                controlPlaneClient,
                config.maxRetries(),
                config.initialBackoff(),
                config.batchSize(),
                utcClock
        );
    }
}
