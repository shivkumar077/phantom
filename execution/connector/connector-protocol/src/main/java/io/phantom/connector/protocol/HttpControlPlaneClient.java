package io.phantom.connector.protocol;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.phantom.connector.security.CredentialRedactor;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Bounded-retry HTTP/JSON implementation of {@link ControlPlaneClient} using exponential backoff with jitter.
 */
public final class HttpControlPlaneClient implements ControlPlaneClient {

    private final URI baseUri;
    private final PcpTransport transport;
    private final ObjectMapper objectMapper;
    private final int maxRetries;
    private final Duration initialBackoff;

    public HttpControlPlaneClient(
            URI baseUri,
            PcpTransport transport,
            int maxRetries,
            Duration initialBackoff
    ) {
        this.baseUri = Objects.requireNonNull(baseUri, "baseUri must not be null");
        this.transport = Objects.requireNonNull(transport, "transport must not be null");
        if (maxRetries < 0 || maxRetries > 10) {
            throw new IllegalArgumentException("maxRetries must be between 0 and 10");
        }
        this.maxRetries = maxRetries;
        this.initialBackoff = Objects.requireNonNull(initialBackoff, "initialBackoff must not be null");
        this.objectMapper = JsonMapper.builder()
                .addModule(new JavaTimeModule())
                .configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false)
                .build();
    }

    @Override
    public EnrollContracts.EnrollResponse enroll(EnrollContracts.EnrollRequest request) {
        return postWithRetry(PcpProtocol.ENROLL_PATH, request, EnrollContracts.EnrollResponse.class);
    }

    @Override
    public HeartbeatContracts.HeartbeatResponse sendHeartbeat(HeartbeatContracts.HeartbeatRequest request) {
        return postWithRetry(PcpProtocol.HEARTBEAT_PATH, request, HeartbeatContracts.HeartbeatResponse.class);
    }

    @Override
    public JobContracts.PollJobsResponse pollJobs(JobContracts.PollJobsRequest request) {
        return postWithRetry(PcpProtocol.POLL_JOBS_PATH, request, JobContracts.PollJobsResponse.class);
    }

    @Override
    public JobContracts.AckJobResponse acknowledgeJob(JobContracts.AckJobRequest request) {
        String path = String.format(PcpProtocol.ACK_JOB_PATH_TEMPLATE, request.jobId());
        return postWithRetry(path, request, JobContracts.AckJobResponse.class);
    }

    @Override
    public ObservationIngestionContracts.IngestObservationsBatchResponse ingestObservations(
            ObservationIngestionContracts.IngestObservationsBatchRequest request
    ) {
        return postWithRetry(
                PcpProtocol.INGEST_OBSERVATIONS_PATH,
                request,
                ObservationIngestionContracts.IngestObservationsBatchResponse.class
        );
    }

    @Override
    public ExperimentExecutionContracts.ReportExperimentLifecycleResponse reportExperimentLifecycle(
            ExperimentExecutionContracts.ReportExperimentLifecycleRequest request
    ) {
        return postWithRetry(
                "/pcp/v1/experiments/events",
                request,
                ExperimentExecutionContracts.ReportExperimentLifecycleResponse.class
        );
    }

    @Override
    public ExperimentExecutionContracts.ReportExperimentResultResponse reportExperimentResult(
            ExperimentExecutionContracts.ReportExperimentResultRequest request
    ) {
        return postWithRetry(
                "/pcp/v1/experiments/results",
                request,
                ExperimentExecutionContracts.ReportExperimentResultResponse.class
        );
    }

    private <T> T postWithRetry(String path, Object payload, Class<T> responseType) {
        URI targetUri = baseUri.resolve(path);
        String body = serialize(payload);
        Map<String, String> headers = Map.of("X-Phantom-Protocol", PcpProtocol.VERSION);

        int attempt = 0;
        while (true) {
            try {
                PcpTransport.TransportResponse response = transport.post(targetUri, body, headers);
                int status = response.statusCode();
                if (status >= 200 && status < 300) {
                    return deserialize(response.body(), responseType);
                }
                boolean retryable = status == 429 || status >= 500;
                if (!retryable || attempt >= maxRetries) {
                    throw new ControlPlaneClientException(
                            "Control plane returned HTTP " + status + " for " + path,
                            status,
                            retryable
                    );
                }
            } catch (IOException ex) {
                if (attempt >= maxRetries) {
                    throw new ControlPlaneClientException(
                            "Transport error calling " + path + ": " + CredentialRedactor.redact(ex.getMessage()),
                            ex,
                            true
                    );
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new ControlPlaneClientException("Interrupted calling " + path, ex, false);
            }

            sleepWithJitter(attempt);
            attempt++;
        }
    }

    private void sleepWithJitter(int attempt) {
        long baseMillis = initialBackoff.toMillis() * (1L << Math.min(attempt, 6));
        if (baseMillis <= 0) {
            return;
        }
        long jitter = ThreadLocalRandom.current().nextLong(0, Math.max(1, baseMillis / 2));
        try {
            Thread.sleep(baseMillis + jitter);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ControlPlaneClientException("Retry backoff interrupted", ex, false);
        }
    }

    private String serialize(Object payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new ControlPlaneClientException("Failed to serialize PCP request", ex, false);
        }
    }

    private <T> T deserialize(String body, Class<T> responseType) {
        try {
            return objectMapper.readValue(body, responseType);
        } catch (JsonProcessingException ex) {
            throw new ControlPlaneClientException("Failed to deserialize PCP response", ex, false);
        }
    }
}
