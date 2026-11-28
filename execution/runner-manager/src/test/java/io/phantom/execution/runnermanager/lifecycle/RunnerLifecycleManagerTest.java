package io.phantom.execution.runnermanager.lifecycle;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RunnerLifecycleManagerTest {

    @Test
    void enforcesValidTransitionsAndIdempotentRegistration() {
        RunnerLifecycleManager manager = new RunnerLifecycleManager();
        UUID jobId = UUID.randomUUID();

        assertThat(manager.registerIfNew(jobId, "phantom-job-1")).isTrue();
        assertThat(manager.registerIfNew(jobId, "phantom-job-1")).isFalse();

        manager.transition(jobId, RunnerState.VALIDATING);
        manager.transition(jobId, RunnerState.PROVISIONING);
        manager.transition(jobId, RunnerState.PROVISIONED);

        assertThatThrownBy(() -> manager.transition(jobId, RunnerState.REQUESTED))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Invalid runner lifecycle transition");
    }
}
