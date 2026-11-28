package io.phantom.connector.orchestration;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConnectorLifecycleManagerTest {

    @Test
    void allowsValidTransitionsAndRejectsInvalidTransitions() {
        ConnectorLifecycleManager manager = new ConnectorLifecycleManager();
        assertThat(manager.currentState()).isEqualTo(ConnectorState.UNREGISTERED);

        manager.transitionTo(ConnectorState.REGISTRATION_PENDING);
        manager.transitionTo(ConnectorState.AUTHENTICATED);
        manager.transitionTo(ConnectorState.CONNECTED);
        manager.transitionTo(ConnectorState.IDLE);
        assertThat(manager.currentState()).isEqualTo(ConnectorState.IDLE);

        assertThatThrownBy(() -> manager.transitionTo(ConnectorState.UNREGISTERED))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Invalid connector lifecycle transition");
    }
}
