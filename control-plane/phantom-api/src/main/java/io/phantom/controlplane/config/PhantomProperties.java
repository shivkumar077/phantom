package io.phantom.controlplane.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Externalized configuration properties for the PHANTOM control plane.
 *
 * @param applicationName    human-readable service identifier
 * @param environment        deployment environment name (e.g. local, staging, production)
 * @param corsAllowedOrigins origins permitted to access control-plane APIs
 */
@ConfigurationProperties(prefix = "phantom")
public record PhantomProperties(
        String applicationName,
        String environment,
        List<String> corsAllowedOrigins
) {
    public PhantomProperties {
        if (applicationName == null || applicationName.isBlank()) {
            applicationName = "phantom-api";
        }
        if (environment == null || environment.isBlank()) {
            environment = "local";
        }
        if (corsAllowedOrigins == null) {
            corsAllowedOrigins = List.of("http://localhost:5173");
        }
    }
}
