package io.phantom.execution.runnermanager.k8s;

import io.fabric8.kubernetes.api.model.HasMetadata;
import io.fabric8.kubernetes.api.model.ServiceAccount;
import io.fabric8.kubernetes.api.model.apps.Deployment;
import io.fabric8.kubernetes.api.model.networking.v1.NetworkPolicy;
import io.fabric8.kubernetes.api.model.rbac.PolicyRule;
import io.fabric8.kubernetes.api.model.rbac.Role;
import io.fabric8.kubernetes.api.model.rbac.RoleBinding;
import io.fabric8.kubernetes.client.utils.Serialization;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class KubernetesManifestSecurityTest {

    private static final Path K8S_DIR = Path.of("..", "..", "infrastructure", "kubernetes");

    @Test
    void rbacGrantsExactJobAndPodPermissionsWithoutSecretsOrWildcards() throws IOException {
        List<HasMetadata> resources = loadAll(K8S_DIR.resolve("01-rbac.yaml"));

        Role role = resources.stream()
                .filter(Role.class::isInstance)
                .map(Role.class::cast)
                .findFirst()
                .orElseThrow();

        assertThat(role.getMetadata().getNamespace()).isEqualTo("phantom-execution");
        assertThat(role.getRules()).hasSize(2);

        PolicyRule jobRule = role.getRules().get(0);
        assertThat(jobRule.getApiGroups()).containsExactly("batch");
        assertThat(jobRule.getResources()).containsExactly("jobs");
        assertThat(jobRule.getVerbs()).containsExactlyInAnyOrder("create", "get", "list", "watch", "delete");

        PolicyRule podRule = role.getRules().get(1);
        assertThat(podRule.getApiGroups()).containsExactly("");
        assertThat(podRule.getResources()).containsExactly("pods");
        assertThat(podRule.getVerbs()).containsExactlyInAnyOrder("get", "list", "watch");

        // No secrets, wildcards, pod/exec, or node access
        assertThat(role.getRules())
                .flatExtracting(PolicyRule::getResources)
                .doesNotContain("*", "secrets", "pods/exec", "nodes", "serviceaccounts");
        assertThat(role.getRules())
                .flatExtracting(PolicyRule::getVerbs)
                .doesNotContain("*");
    }

    @Test
    void untrustedRunnerServiceAccountHasNoTokenAutomountAndNoRoleBinding() throws IOException {
        List<HasMetadata> resources = loadAll(K8S_DIR.resolve("01-rbac.yaml"));

        ServiceAccount untrustedSa = resources.stream()
                .filter(ServiceAccount.class::isInstance)
                .map(ServiceAccount.class::cast)
                .filter(sa -> "phantom-runner-untrusted".equals(sa.getMetadata().getName()))
                .findFirst()
                .orElseThrow();

        assertThat(untrustedSa.getAutomountServiceAccountToken()).isFalse();

        List<RoleBinding> bindings = resources.stream()
                .filter(RoleBinding.class::isInstance)
                .map(RoleBinding.class::cast)
                .toList();

        assertThat(bindings).allSatisfy(binding ->
                assertThat(binding.getSubjects())
                        .extracting(s -> s.getName())
                        .doesNotContain("phantom-runner-untrusted")
        );
    }

    @Test
    void networkPolicyTargetsOnlyRunnerPodsAndNotRunnerManager() throws IOException {
        NetworkPolicy policy = (NetworkPolicy) loadAll(K8S_DIR.resolve("03-network-policy.yaml")).getFirst();
        Deployment manager = (Deployment) loadAll(K8S_DIR.resolve("04-runner-manager-deployment.yaml")).getFirst();

        assertThat(policy.getSpec().getPodSelector().getMatchLabels())
                .containsEntry("app.kubernetes.io/name", "phantom-runner");
        assertThat(policy.getSpec().getPolicyTypes()).containsExactlyInAnyOrder("Ingress", "Egress");
        assertThat(policy.getSpec().getIngress()).isEmpty();
        assertThat(policy.getSpec().getEgress()).isEmpty();

        assertThat(manager.getSpec().getTemplate().getMetadata().getLabels())
                .containsEntry("app.kubernetes.io/name", "phantom-runner-manager");
        assertThat(manager.getSpec().getTemplate().getSpec().getServiceAccountName())
                .isEqualTo("phantom-runner-manager");
    }

    @SuppressWarnings("unchecked")
    private List<HasMetadata> loadAll(Path path) throws IOException {
        try (InputStream is = Files.newInputStream(path)) {
            Object unmarshalled = Serialization.unmarshal(is);
            if (unmarshalled instanceof List<?> list) {
                return (List<HasMetadata>) list;
            }
            return List.of((HasMetadata) unmarshalled);
        }
    }
}
