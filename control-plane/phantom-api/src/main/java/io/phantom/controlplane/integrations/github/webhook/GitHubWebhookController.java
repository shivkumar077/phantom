package io.phantom.controlplane.integrations.github.webhook;

import io.phantom.controlplane.integrations.github.config.GitHubAppProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Receives GitHub App webhooks, verifies HMAC-SHA256 signatures over raw bytes
 * before deserialization, and delegates to {@link GitHubWebhookService}.
 */
@RestController
@RequestMapping("/api/v1/integrations/github")
public class GitHubWebhookController {

    private final GitHubAppProperties properties;
    private final GitHubWebhookSignatureVerifier signatureVerifier;
    private final GitHubWebhookService webhookService;

    public GitHubWebhookController(
            GitHubAppProperties properties,
            GitHubWebhookSignatureVerifier signatureVerifier,
            GitHubWebhookService webhookService
    ) {
        this.properties = properties;
        this.signatureVerifier = signatureVerifier;
        this.webhookService = webhookService;
    }

    @PostMapping(
            value = "/webhooks",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<GitHubWebhookResponse> receiveWebhook(
            @RequestHeader(value = "X-GitHub-Delivery", required = false) String deliveryId,
            @RequestHeader(value = "X-GitHub-Event", required = false) String eventType,
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String signature256,
            @RequestBody(required = false) byte[] rawBody
    ) {
        if (deliveryId == null || deliveryId.isBlank() || eventType == null || eventType.isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        if (rawBody == null || rawBody.length == 0) {
            return ResponseEntity.badRequest().build();
        }
        if (rawBody.length > properties.maxWebhookPayloadBytes()) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
        }
        if (!signatureVerifier.isValid(rawBody, signature256)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        GitHubWebhookService.ProcessingOutcome outcome =
                webhookService.processWebhook(deliveryId, eventType, rawBody);

        return switch (outcome.disposition()) {
            case PROCESSED, DUPLICATE, IGNORED -> ResponseEntity.ok(outcome.response());
            case UNAUTHORIZED -> ResponseEntity.status(HttpStatus.FORBIDDEN).body(outcome.response());
            case MALFORMED -> ResponseEntity.badRequest().body(outcome.response());
        };
    }
}
