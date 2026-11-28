package io.phantom.controlplane.health;

import io.phantom.controlplane.config.PhantomProperties;
import org.springframework.boot.actuate.health.HealthComponent;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;

/**
 * Evaluates control-plane health using Spring Boot Actuator.
 */
@Service
public class HealthService {

    private final HealthEndpoint healthEndpoint;
    private final PhantomProperties properties;
    private final Clock clock;

    public HealthService(HealthEndpoint healthEndpoint, PhantomProperties properties) {
        this.healthEndpoint = healthEndpoint;
        this.properties = properties;
        this.clock = Clock.systemUTC();
    }

    public HealthResponse getHealth() {
        HealthComponent component = healthEndpoint.health();
        String status = component != null && component.getStatus() != null
                ? component.getStatus().getCode()
                : "UNKNOWN";
        return new HealthResponse(
                properties.applicationName(),
                status,
                Instant.now(clock)
        );
    }
}
