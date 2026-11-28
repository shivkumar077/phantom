package io.phantom.connector.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Entry point for the PHANTOM customer-side Java connector.
 * Runs without an inbound HTTP server to uphold outbound-only communication.
 */
@SpringBootApplication
@EnableConfigurationProperties(ConnectorProperties.class)
public class PhantomConnectorApplication {

    public static void main(String[] args) {
        SpringApplication.run(PhantomConnectorApplication.class, args);
    }
}
