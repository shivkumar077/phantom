package io.phantom.controlplane.domain.identity;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

import java.util.ArrayList;
import java.util.List;

/**
 * Multi-chain Spring Security configuration enforcing strict separation between:
 * 1) Outbound connector mTLS (/pcp/v1/**)
 * 2) Public health & HMAC-verified GitHub webhooks
 * 3) Human OIDC JWT Resource Server (/api/v1/me/**, /api/v1/tenants/**, /api/v1/roles/**,
 *    /api/v1/safety-policy, /api/v1/environments/{id}/safety-policy, /api/v1/topologies/{id}/experiments/**)
 * 4) Hybrid Human OIDC JWT / Connector mTLS Digital Twin, Analysis & Simulation endpoints
 *    (/api/v1/projects/{id}/topologies/**, /api/v1/topologies/**)
 * 5) Deny-by-default fallback for any unmapped /api/v1/** route
 */
@Configuration
@EnableConfigurationProperties(OidcSecurityProperties.class)
public class SecurityConfiguration {

    @Bean
    @Order(1)
    SecurityFilterChain connectorPcpFilterChain(HttpSecurity http) throws Exception {
        return http
                .securityMatcher("/pcp/v1/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain publicHealthAndWebhookFilterChain(HttpSecurity http) throws Exception {
        return http
                .securityMatcher("/api/v1/health", "/actuator/health/**", "/api/v1/integrations/github/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .build();
    }

    @Bean
    @Order(3)
    SecurityFilterChain humanOidcFilterChain(HttpSecurity http) throws Exception {
        return http
                .securityMatcher(
                        "/api/v1/me/**",
                        "/api/v1/tenants/**",
                        "/api/v1/roles/**",
                        "/api/v1/safety-policy",
                        "/api/v1/environments/*/safety-policy",
                        "/api/v1/topologies/*/experiments/**"
                )
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                .build();
    }

    @Bean
    @Order(5)
    SecurityFilterChain fallbackDenyFilterChain(HttpSecurity http) throws Exception {
        return http
                .securityMatcher("/api/v1/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().denyAll())
                .build();
    }

    @Bean
    @Order(4)
    SecurityFilterChain digitalTwinHybridFilterChain(HttpSecurity http) throws Exception {
        return http
                .securityMatcher("/api/v1/projects/*/topologies/**", "/api/v1/topologies/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Allows mTLS connector requests (validated in DigitalTwinAuthorizationService) OR
                // OIDC Bearer JWTs (validated here by OAuth2 Resource Server before reaching controllers).
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                .build();
    }

    @Bean
    @Order(5)
    SecurityFilterChain fallbackDenyFilterChain(HttpSecurity http) throws Exception {
        return http
                .securityMatcher("/api/v1/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().denyAll())
                .build();
    }

    @Bean
    JwtDecoder jwtDecoder(OidcSecurityProperties props) {
        String jwkSetUri = props.jwkSetUri();
        String issuerUri = props.issuerUri();
        if ((jwkSetUri == null || jwkSetUri.isBlank()) && (issuerUri == null || issuerUri.isBlank())) {
            // Fail closed when OIDC provider is not configured
            return token -> {
                throw new JwtException("OIDC identity provider is not configured (fail-closed)");
            };
        }
        String effectiveJwks = (jwkSetUri != null && !jwkSetUri.isBlank())
                ? jwkSetUri
                : issuerUri.replaceAll("/+$", "") + "/.well-known/jwks.json";
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(effectiveJwks).build();

        List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>();
        validators.add(new JwtTimestampValidator());
        if (issuerUri != null && !issuerUri.isBlank()) {
            validators.add(new JwtIssuerValidator(issuerUri));
        }
        if (!props.acceptedAudiences().isEmpty()) {
            validators.add(new AudienceValidator(props.acceptedAudiences()));
        }
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(validators));
        return decoder;
    }

    /**
     * Validates that at least one configured audience is present in the JWT 'aud' claim.
     */
    static final class AudienceValidator implements OAuth2TokenValidator<Jwt> {

        private final List<String> acceptedAudiences;

        AudienceValidator(List<String> acceptedAudiences) {
            this.acceptedAudiences = List.copyOf(acceptedAudiences);
        }

        @Override
        public OAuth2TokenValidatorResult validate(Jwt jwt) {
            List<String> aud = jwt.getAudience();
            if (aud != null && aud.stream().anyMatch(acceptedAudiences::contains)) {
                return OAuth2TokenValidatorResult.success();
            }
            return OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "JWT audience is not accepted", null));
        }
    }
}
