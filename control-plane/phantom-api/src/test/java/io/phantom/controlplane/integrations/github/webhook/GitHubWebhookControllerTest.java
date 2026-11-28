package io.phantom.controlplane.integrations.github.webhook;

import io.phantom.controlplane.integrations.github.config.GitHubAppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GitHubWebhookControllerTest {

    private static final String SECRET = "test-webhook-secret-value";

    private final GitHubAppProperties properties = new GitHubAppProperties(
            "12345", null, SECRET, URI.create("https://api.github.com"), 1_048_576, 60);
    private final GitHubWebhookSignatureVerifier verifier = new GitHubWebhookSignatureVerifier(properties);
    private final GitHubWebhookService webhookService = mock(GitHubWebhookService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new GitHubWebhookController(properties, verifier, webhookService))
            .build();

    @Test
    void acceptsValidSignatureAndDelegates() throws Exception {
        byte[] body = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);
        UUID jobId = UUID.randomUUID();
        when(webhookService.processWebhook(eq("deliv-1"), eq("pull_request"), any()))
                .thenReturn(new GitHubWebhookService.ProcessingOutcome(
                        GitHubWebhookService.Disposition.PROCESSED,
                        new GitHubWebhookResponse("deliv-1", "pull_request", "PROCESSED", jobId)));

        mockMvc.perform(post("/api/v1/integrations/github/webhooks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Delivery", "deliv-1")
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-Hub-Signature-256", sign(body))
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSED"))
                .andExpect(jsonPath("$.jobId").value(jobId.toString()));
    }

    @Test
    void rejectsInvalidSignature() throws Exception {
        byte[] body = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);

        mockMvc.perform(post("/api/v1/integrations/github/webhooks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Delivery", "deliv-2")
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-Hub-Signature-256", "sha256=" + "0".repeat(64))
                        .content(body))
                .andExpect(status().isUnauthorized());

        verify(webhookService, never()).processWebhook(any(), any(), any());
    }

    @Test
    void rejectsMissingSignature() throws Exception {
        byte[] body = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);

        mockMvc.perform(post("/api/v1/integrations/github/webhooks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Delivery", "deliv-3")
                        .header("X-GitHub-Event", "pull_request")
                        .content(body))
                .andExpect(status().isUnauthorized());

        verify(webhookService, never()).processWebhook(any(), any(), any());
    }

    @Test
    void rejectsMissingDeliveryId() throws Exception {
        byte[] body = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);

        mockMvc.perform(post("/api/v1/integrations/github/webhooks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-Hub-Signature-256", sign(body))
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    private String sign(byte[] body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body));
    }
}
