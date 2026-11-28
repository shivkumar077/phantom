package io.phantom.execution.checkout;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Executes Git using {@link ProcessBuilder} with explicit argument lists and redacted errors.
 */
public final class ProcessBuilderGitExecutor implements GitCommandExecutor {

    private static final long TIMEOUT_SECONDS = 120;

    @Override
    public GitResult execute(Path workingDir, List<String> args, ScopedCheckoutCredential credential) {
        List<String> command = new ArrayList<>();
        command.add("git");
        command.addAll(args);

        ProcessBuilder pb = new ProcessBuilder(command);
        if (workingDir != null) {
            pb.directory(workingDir.toFile());
        }
        pb.environment().put("GIT_TERMINAL_PROMPT", "0");

        try {
            Process process = pb.start();
            boolean finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new IllegalStateException("Git command timed out");
            }
            String stdout = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            String stderr = redact(new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8), credential);
            return new GitResult(process.exitValue(), stdout, stderr);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Git command interrupted", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Git command failed: " + redact(ex.getMessage(), credential));
        }
    }

    public static String redact(String text, ScopedCheckoutCredential credential) {
        if (text == null) {
            return null;
        }
        String sanitized = text.replaceAll("https://[^@\\s]+@", "https://[REDACTED]@");
        if (credential != null && !credential.isCleared()) {
            String raw = new String(credential.tokenChars());
            sanitized = sanitized.replace(raw, "[REDACTED]");
        }
        return sanitized;
    }
}
