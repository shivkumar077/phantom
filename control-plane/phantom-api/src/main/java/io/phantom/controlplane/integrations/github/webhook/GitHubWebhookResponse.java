package io.phantom.controlplane.integrations.github.webhook;

import java.util.UUID;

/**
 * Safe, non-sensitive response returned to GitHub webhook deliveries.
 */
public record GitHubWebhookResponse(
        String deliveryId,
        String eventType,
        String status,
        UUID jobId
) {
}
