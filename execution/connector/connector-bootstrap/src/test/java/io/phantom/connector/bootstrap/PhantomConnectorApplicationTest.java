package io.phantom.connector.bootstrap;

import io.phantom.connector.orchestration.ConnectorLifecycleManager;
import io.phantom.connector.orchestration.ConnectorState;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class PhantomConnectorApplicationTest {

    @Autowired
    private ConnectorLifecycleManager lifecycleManager;

    @Test
    void contextLoadsWithoutWebServer() {
        assertThat(lifecycleManager.currentState()).isEqualTo(ConnectorState.UNREGISTERED);
    }
}
