package io.phantom.controlplane;

import io.phantom.controlplane.config.PhantomProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Entry point for the PHANTOM SaaS Control Plane API.
 */
@SpringBootApplication
@EnableConfigurationProperties(PhantomProperties.class)
public class PhantomApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(PhantomApiApplication.class, args);
    }
}
