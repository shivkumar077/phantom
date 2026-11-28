package io.phantom.connector.protocol;

import java.io.IOException;
import java.net.URI;
import java.util.Map;

/**
 * Mockable outbound HTTP transport abstraction for PCP v1.
 */
public interface PcpTransport {

    TransportResponse post(URI uri, String jsonBody, Map<String, String> headers)
            throws IOException, InterruptedException;

    record TransportResponse(int statusCode, String body) {
    }
}
