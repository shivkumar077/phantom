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
    void enforcesIsolationPathTraversalAndCleanup() throws Exception {
        WorkspaceStager stager = new WorkspaceStager();
        UUID job1 = UUID.randomUUID();
        UUID job2 = UUID.randomUUID();

        Path ws1 = stager.createJobWorkspace(tempDir, job1);
        Path ws2 = stager.createJobWorkspace(tempDir, job2);
        assertThat(ws1).isNotEqualTo(ws2);

        assertThatThrownBy(() -> stager.resolveSafeChild(ws1, "../../etc/passwd"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Path traversal");

        Files.writeString(ws1.resolve("pom.xml"), "<project/>");
        assertThat(stager.verifySizeAndNoSymlinks(ws1, 1024L)).isGreaterThan(0);

        stager.cleanup(ws1);
        assertThat(Files.exists(ws1)).isFalse();
        assertThat(Files.exists(ws2)).isTrue();
    }
}
