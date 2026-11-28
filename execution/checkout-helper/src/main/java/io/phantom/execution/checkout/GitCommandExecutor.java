package io.phantom.execution.checkout;

import java.nio.file.Path;
import java.util.List;

/**
 * Safe, argument-array Git execution abstraction (never uses shell string concatenation).
 */
public interface GitCommandExecutor {

    GitResult execute(Path workingDir, List<String> args, ScopedCheckoutCredential credential);

    record GitResult(int exitCode, String stdout, String stderr) {
    }
}
