package io.phantom.execution.checkout.transfer;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.UUID;
import java.util.concurrent.Executors;

/**
 * Customer-side trusted HTTP workspace transfer server.
 * Enforces single-use Bearer tokens and exact tenant/job/attempt/repo/commit bindings.
 */
public final class LocalWorkspaceTransferServer implements AutoCloseable {

    private final HttpServer server;
    private final WorkspaceTransferRegistry registry;

    public LocalWorkspaceTransferServer(WorkspaceTransferRegistry registry, int port) throws IOException {
        this.registry = registry;
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        this.server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        this.server.createContext("/transfer/v1/upload", this::handleUpload);
        this.server.createContext("/transfer/v1/download", this::handleDownload);
    }

    public void start() {
        server.start();
    }

    public URI baseUri() {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void handleUpload(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendStatus(exchange, 405, "Method Not Allowed");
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

            byte[] body = exchange.getRequestBody().readAllBytes();
            WorkspaceTransferBinding binding = new WorkspaceTransferBinding(
                    tenantId, jobId, attempt, repoId, commitSha, archiveSha, body.length);
            registry.stageArchive(token, binding, body);
            sendStatus(exchange, 201, "STAGED");
        } catch (SecurityException ex) {
            sendStatus(exchange, 403, ex.getMessage());
        } catch (IllegalArgumentException | IllegalStateException ex) {
            sendStatus(exchange, 400, ex.getMessage());
        }
    }

    private void handleDownload(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendStatus(exchange, 405, "Method Not Allowed");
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
            sendStatus(exchange, 403, ex.getMessage());
        } catch (IllegalArgumentException | IllegalStateException ex) {
            sendStatus(exchange, 400, ex.getMessage());
        }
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
        byte[] bytes = message.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(code, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
