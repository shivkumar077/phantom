package io.phantom.controlplane;

import io.phantom.controlplane.config.PhantomProperties;
import io.phantom.controlplane.integrations.github.config.GitHubAppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Entry point for the PHANTOM SaaS Control Plane API.
 */
@SpringBootApplication
@EnableConfigurationProperties({PhantomProperties.class, GitHubAppProperties.class})
public class PhantomApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(PhantomApiApplication.class, args);
    }
}
