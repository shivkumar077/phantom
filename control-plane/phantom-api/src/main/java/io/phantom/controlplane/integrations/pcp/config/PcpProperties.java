package io.phantom.controlplane.integrations.pcp.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Externalized configuration for PCP v1 control-plane dispatch, leasing, and manifest signing.
 */
@ConfigurationProperties(prefix = "phantom.pcp")
public record PcpProperties(
        String signingKeyId,
        String signingPrivateKeyBase64,
        Duration leaseDuration,
        Duration manifestTtl,
        Duration heartbeatDegradedThreshold,
        Duration heartbeatDisconnectedThreshold,
        int maxTelemetryBatchSize,
        int maxResultsPayloadBytes,
        String defaultRunnerImageDigest
) {
    public PcpProperties {
        if (signingKeyId == null || signingKeyId.isBlank()) {
            signingKeyId = "phantom-cp-default";
        }
        if (leaseDuration == null || leaseDuration.isNegative() || leaseDuration.isZero()) {
            leaseDuration = Duration.ofMinutes(5);
        }
        if (manifestTtl == null || manifestTtl.isNegative() || manifestTtl.isZero()) {
            manifestTtl = Duration.ofMinutes(15);
        }
        if (heartbeatDegradedThreshold == null) {
            heartbeatDegradedThreshold = Duration.ofMinutes(2);
        }
        if (heartbeatDisconnectedThreshold == null) {
            heartbeatDisconnectedThreshold = Duration.ofMinutes(5);
        }
        if (maxTelemetryBatchSize <= 0) {
            maxTelemetryBatchSize = 100;
        }
        if (maxResultsPayloadBytes <= 0) {
            maxResultsPayloadBytes = 65_536;
        }
        if (defaultRunnerImageDigest == null || defaultRunnerImageDigest.isBlank()) {
            defaultRunnerImageDigest = "sha256:" + "0".repeat(64);
        }
    }
}
