package io.phantom.execution.checkout.transfer;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.Executors;

/**
 * Customer-side trusted workspace transfer server.
 * Supports TLS 1.3 / mTLS via {@link HttpsServer} when an {@link SSLContext} is provided,
 * enforces bounded streaming reads (preventing upload OOM), and returns sanitized error codes.
 */
public final class LocalWorkspaceTransferServer implements AutoCloseable {

    private final HttpServer server;
    private final WorkspaceTransferRegistry registry;
    private final boolean tlsEnabled;

    public LocalWorkspaceTransferServer(
            WorkspaceTransferRegistry registry,
            int port,
            SSLContext sslContext,
            boolean requireClientAuth
    ) throws IOException {
        this.registry = registry;
        this.tlsEnabled = sslContext != null;
        InetSocketAddress address = new InetSocketAddress(InetAddress.getLoopbackAddress(), port);

        if (sslContext != null) {
            HttpsServer httpsServer = HttpsServer.create(address, 0);
            httpsServer.setHttpsConfigurator(new HttpsConfigurator(sslContext) {
                @Override
                public void configure(HttpsParameters params) {
                    SSLParameters sslParams = getSSLContext().getDefaultSSLParameters();
                    sslParams.setNeedClientAuth(requireClientAuth);
                    params.setSSLParameters(sslParams);
                }
            });
            this.server = httpsServer;
        } else {
            this.server = HttpServer.create(address, 0);
        }

        this.server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        this.server.createContext("/transfer/v1/upload", this::handleUpload);
        this.server.createContext("/transfer/v1/download", this::handleDownload);
    }

    public void start() {
        server.start();
    }

    public URI baseUri() {
        String scheme = tlsEnabled ? "https" : "http";
        return URI.create(scheme + "://127.0.0.1:" + server.getAddress().getPort());
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void handleUpload(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendStatus(exchange, 405, "METHOD_NOT_ALLOWED");
            return;
        }
        try {
            String token = extractBearerToken(exchange);
            UUID tenantId = UUID.fromString(requireHeader(exchange, "X-Phantom-Tenant-Id"));
            UUID jobId = UUID.fromString(requireHeader(exchange, "X-Phantom-Job-Id"));
            int attempt = Integer.parseInt(requireHeader(exchange, "X-Phantom-Attempt-Number"));
            String repoId = requireHeader(exchange, "X-Phantom-Repository-Id");
            String commitSha = requireHeader(exchange, "X-Phantom-Commit-Sha");
            String archiveSha = requireHeader(exchange, "X-Phantom-Archive-Sha256");

            byte[] body = readBounded(exchange.getRequestBody(), registry.maxArchiveBytes());
            WorkspaceTransferBinding binding = new WorkspaceTransferBinding(
                    tenantId, jobId, attempt, repoId, commitSha, archiveSha, body.length);
            registry.stageArchive(token, binding, body);
            sendStatus(exchange, 201, "STAGED");
        } catch (PayloadTooLargeException ex) {
            sendStatus(exchange, 413, "PAYLOAD_TOO_LARGE");
        } catch (SecurityException ex) {
            sendStatus(exchange, 403, "FORBIDDEN");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            sendStatus(exchange, 400, "BAD_REQUEST");
        }
    }

    private void handleDownload(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendStatus(exchange, 405, "METHOD_NOT_ALLOWED");
            return;
        }
        try {
            String token = extractBearerToken(exchange);
            UUID tenantId = UUID.fromString(requireHeader(exchange, "X-Phantom-Tenant-Id"));
            UUID jobId = UUID.fromString(requireHeader(exchange, "X-Phantom-Job-Id"));
            int attempt = Integer.parseInt(requireHeader(exchange, "X-Phantom-Attempt-Number"));
            String repoId = requireHeader(exchange, "X-Phantom-Repository-Id");
            String commitSha = requireHeader(exchange, "X-Phantom-Commit-Sha");

            WorkspaceTransferRegistry.StagedEntry entry = registry.consumeStagedArchive(
                    token, tenantId, jobId, attempt, repoId, commitSha);

            exchange.getResponseHeaders().add("X-Phantom-Archive-Sha256", entry.binding().archiveSha256());
            exchange.getResponseHeaders().add("Content-Type", "application/zip");
            byte[] data = entry.archiveBytes();
            exchange.sendResponseHeaders(200, data.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(data);
            }
        } catch (SecurityException ex) {
            sendStatus(exchange, 403, "FORBIDDEN");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            sendStatus(exchange, 400, "BAD_REQUEST");
        }
    }

    private static byte[] readBounded(InputStream is, long maxBytes) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        long total = 0;
        int read;
        while ((read = is.read(buf)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new PayloadTooLargeException();
            }
            baos.write(buf, 0, read);
        }
        return baos.toByteArray();
    }

    private static String extractBearerToken(HttpExchange exchange) {
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        if (auth == null || !auth.startsWith("Bearer ")) {
            throw new SecurityException("Missing Bearer transfer token");
        }
        return auth.substring("Bearer ".length()).trim();
    }

    private static String requireHeader(HttpExchange exchange, String name) {
        String val = exchange.getRequestHeaders().getFirst(name);
        if (val == null || val.isBlank()) {
            throw new IllegalArgumentException("Missing required header: " + name);
        }
        return val.trim();
    }

    private static void sendStatus(HttpExchange exchange, int code, String message) throws IOException {
        byte[] bytes = message.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(code, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static final class PayloadTooLargeException extends RuntimeException {
    }
}
