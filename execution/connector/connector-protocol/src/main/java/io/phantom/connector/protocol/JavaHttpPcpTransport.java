package io.phantom.connector.protocol;

import javax.net.ssl.SSLContext;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;

/**
 * Standard java.net.http.HttpClient-based PCP v1 transport with strict TLS and timeouts.
 */
public final class JavaHttpPcpTransport implements PcpTransport {

    private final HttpClient httpClient;
    private final Duration requestTimeout;

    public JavaHttpPcpTransport(SSLContext sslContext, Duration connectTimeout, Duration requestTimeout) {
        Objects.requireNonNull(sslContext, "sslContext must not be null");
        this.requestTimeout = Objects.requireNonNull(requestTimeout, "requestTimeout must not be null");
        this.httpClient = HttpClient.newBuilder()
                .sslContext(sslContext)
                .connectTimeout(Objects.requireNonNull(connectTimeout, "connectTimeout must not be null"))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public TransportResponse post(URI uri, String jsonBody, Map<String, String> headers)
            throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .timeout(requestTimeout)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody));
        if (headers != null) {
            headers.forEach(builder::header);
        }
        HttpResponse<String> response = httpClient.send(
                builder.build(), HttpResponse.BodyHandlers.ofString());
        return new TransportResponse(response.statusCode(), response.body());
    }
}
