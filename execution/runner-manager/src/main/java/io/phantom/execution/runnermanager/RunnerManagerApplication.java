package io.phantom.execution.runnermanager;

import io.phantom.execution.runnermanager.policy.RunnerManagerProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Entry point for the PHANTOM trusted runner manager.
 */
@SpringBootApplication
@EnableConfigurationProperties(RunnerManagerProperties.class)
public class RunnerManagerApplication {

    public static void main(String[] args) {
        SpringApplication.run(RunnerManagerApplication.class, args);
    }
}
