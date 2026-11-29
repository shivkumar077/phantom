package io.phantom.controlplane.domain.identity;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Configurable OIDC Resource Server settings. Fail-closed when unconfigured.
 */
@ConfigurationProperties(prefix = "phantom.security.oidc")
public record OidcSecurityProperties(
        String issuerUri,
        String jwkSetUri,
        List<String> acceptedAudiences
) {
    public OidcSecurityProperties {
        acceptedAudiences = acceptedAudiences == null ? List.of() : List.copyOf(acceptedAudiences);
    }
}
