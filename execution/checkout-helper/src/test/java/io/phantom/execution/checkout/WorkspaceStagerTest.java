package io.phantom.execution.checkout;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkspaceStagerTest {

    @TempDir
    Path tempDir;

    @Test
    void enforcesTenantJobAttemptIsolationPathTraversalAndCleanup() throws Exception {
        WorkspaceStager stager = new WorkspaceStager();
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        UUID job1 = UUID.randomUUID();
        UUID job2 = UUID.randomUUID();

        Path wsA1 = stager.createAttemptWorkspace(tempDir, tenantA, job1, 1);
        Path wsA2 = stager.createAttemptWorkspace(tempDir, tenantA, job2, 1);
        Path wsB1 = stager.createAttemptWorkspace(tempDir, tenantB, job1, 1);

        assertThat(wsA1).isNotEqualTo(wsA2);
        assertThat(wsA1).isNotEqualTo(wsB1);

        assertThatThrownBy(() -> stager.resolveSafeChild(wsA1, "../../etc/passwd"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Path traversal");

        Files.writeString(wsA1.resolve("pom.xml"), "<project/>");
        assertThat(stager.verifySizeAndNoSymlinks(wsA1, 1024L)).isGreaterThan(0);

        // Oversized workspace rejected
        assertThatThrownBy(() -> stager.verifySizeAndNoSymlinks(wsA1, 2L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exceeds maximum size");

        stager.cleanup(wsA1);
        assertThat(Files.exists(wsA1)).isFalse();
        assertThat(Files.exists(wsA2)).isTrue();
        assertThat(Files.exists(wsB1)).isTrue();
    }
}
