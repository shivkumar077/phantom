package io.phantom.execution.runnermanager.service;

import io.fabric8.kubernetes.api.model.batch.v1.Job;
import io.fabric8.kubernetes.api.model.batch.v1.JobConditionBuilder;
import io.fabric8.kubernetes.api.model.batch.v1.JobStatusBuilder;
import io.fabric8.kubernetes.client.KubernetesClient;
import io.fabric8.kubernetes.client.server.mock.EnableKubernetesMockClient;
import io.phantom.execution.runnermanager.k8s.KubernetesJobProvisioner;
import io.phantom.execution.runnermanager.k8s.KubernetesJobSpecBuilder;
import io.phantom.execution.runnermanager.lifecycle.ExecutionRecord;
import io.phantom.execution.runnermanager.lifecycle.RunnerLifecycleManager;
import io.phantom.execution.runnermanager.lifecycle.RunnerState;
import io.phantom.execution.runnermanager.model.ExecutionRequest;
import io.phantom.execution.runnermanager.model.ExecutionResult;
import io.phantom.execution.runnermanager.model.RunnerExecutionProfile;
import io.phantom.execution.runnermanager.policy.ExecutionPolicyValidator;
import io.phantom.execution.runnermanager.policy.RunnerManagerProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@EnableKubernetesMockClient(crud = true)
class RunnerManagerServiceTest {

    KubernetesClient client;

    private RunnerManagerService service;
    private RunnerManagerProperties properties;

    @BeforeEach
    void setUp() {
        properties = RunnerManagerProperties.defaults();
        service = new RunnerManagerService(
                new ExecutionPolicyValidator(properties),
                new RunnerLifecycleManager(Clock.systemUTC()),
                new KubernetesJobSpecBuilder(properties),
                new KubernetesJobProvisioner(client, properties, Clock.systemUTC())
        );
    }

    @Test
    void provisionsJobIdempotentlyHandlesTimeoutAndCleansUp() {
        UUID jobId = UUID.randomUUID();
        ExecutionRequest request = new ExecutionRequest(
                jobId,
                UUID.randomUUID(),
                UUID.randomUUID(),
                1,
                "a".repeat(40),
                RunnerExecutionProfile.JAVA_UNIT_TEST,
                "ghcr.io/shivkumar077/phantom-java-runner@sha256:" + "a".repeat(64),
                1000,
                1024,
                Duration.ofMinutes(5),
                "ISOLATED",
                "corr-mock-1"
        );

        ExecutionRecord first = service.provision(request);
        ExecutionRecord duplicate = service.provision(request);

        assertThat(first.state()).isEqualTo(RunnerState.PROVISIONED);
        assertThat(duplicate.kubernetesJobName()).isEqualTo(first.kubernetesJobName());
        assertThat(client.batch().v1().jobs().inNamespace("phantom-execution").list().getItems())
                .hasSize(1);

        // Simulate Kubernetes Job DeadlineExceeded timeout
        Job k8sJob = client.batch().v1().jobs()
                .inNamespace("phantom-execution")
                .withName(first.kubernetesJobName())
                .get();
        k8sJob.setStatus(new JobStatusBuilder()
                .withFailed(1)
                .withConditions(new JobConditionBuilder()
                        .withType("Failed")
                        .withStatus("True")
                        .withReason("DeadlineExceeded")
                        .build())
                .build());
        client.batch().v1().jobs()
                .inNamespace("phantom-execution")
                .resource(k8sJob)
                .updateStatus();

        ExecutionResult result = service.collectStatus(jobId);
        assertThat(result.status()).isEqualTo(RunnerState.TIMED_OUT);
        assertThat(result.failureCode()).isEqualTo("DEADLINE_EXCEEDED");

        ExecutionRecord cleaned = service.cleanup(jobId);
        assertThat(cleaned.state()).isEqualTo(RunnerState.CLEANED_UP);
        assertThat(client.batch().v1().jobs()
                .inNamespace("phantom-execution")
                .withName(first.kubernetesJobName())
                .get()).isNull();
    }
}
