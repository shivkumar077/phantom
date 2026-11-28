package io.phantom.connector.manifest;

/**
 * Validates an execution manifest against local customer-side security and resource policies.
 */
public interface ManifestPolicyValidator {

    void validate(ExecutionManifestPayload payload);
}
