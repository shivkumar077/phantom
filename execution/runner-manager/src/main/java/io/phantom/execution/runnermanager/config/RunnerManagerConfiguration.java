package io.phantom.execution.runnermanager.config;

import io.fabric8.kubernetes.client.KubernetesClient;
import io.fabric8.kubernetes.client.KubernetesClientBuilder;
import io.phantom.execution.runnermanager.k8s.KubernetesJobProvisioner;
import io.phantom.execution.runnermanager.k8s.KubernetesJobSpecBuilder;
import io.phantom.execution.runnermanager.lifecycle.RunnerLifecycleManager;
import io.phantom.execution.runnermanager.policy.ExecutionPolicyValidator;
import io.phantom.execution.runnermanager.policy.RunnerManagerProperties;
import io.phantom.execution.runnermanager.service.RunnerManagerService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class RunnerManagerConfiguration {

    @Bean
    Clock runnerClock() {
        return Clock.systemUTC();
    }

    @Bean
    ExecutionPolicyValidator executionPolicyValidator(RunnerManagerProperties properties) {
        return new ExecutionPolicyValidator(properties);
    }

    @Bean
    RunnerLifecycleManager runnerLifecycleManager(Clock runnerClock) {
        return new RunnerLifecycleManager(runnerClock);
    }

    @Bean
    KubernetesJobSpecBuilder kubernetesJobSpecBuilder(RunnerManagerProperties properties) {
        return new KubernetesJobSpecBuilder(properties);
    }

    @Bean(destroyMethod = "close")
    KubernetesClient kubernetesClient() {
        return new KubernetesClientBuilder().build();
    }

    @Bean
    KubernetesJobProvisioner kubernetesJobProvisioner(
            KubernetesClient kubernetesClient,
            RunnerManagerProperties properties,
            Clock runnerClock
    ) {
        return new KubernetesJobProvisioner(kubernetesClient, properties, runnerClock);
    }

    @Bean
    RunnerManagerService runnerManagerService(
            ExecutionPolicyValidator policyValidator,
            RunnerLifecycleManager lifecycleManager,
            KubernetesJobSpecBuilder jobSpecBuilder,
            KubernetesJobProvisioner jobProvisioner
    ) {
        return new RunnerManagerService(
                policyValidator, lifecycleManager, jobSpecBuilder, jobProvisioner);
    }
}
