package io.phantom.connector.manifest;

/**
 * Signed execution manifest envelope delivered by the control plane.
 */
public record SignedExecutionManifest(
        ExecutionManifestPayload payload,
        String keyId,
        String signatureBase64
) {
}
