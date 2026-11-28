package io.phantom.controlplane.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC configuration for the control-plane API.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final PhantomProperties properties;

    public WebConfig(PhantomProperties properties) {
        this.properties = properties;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(properties.corsAllowedOrigins().toArray(String[]::new))
                .allowedMethods("GET", "OPTIONS")
                .maxAge(3600);
    }
}
