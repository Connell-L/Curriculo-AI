package dev.connell.curriculo;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Browsers may call the API from the site's own address only; a request from any other origin gets a
 * 403. This doesn't stop clients that aren't browsers, so it is not a spending limit.
 */
@Configuration
class CorsConfig implements WebMvcConfigurer {

    private final String allowedOrigin;

    CorsConfig(@Value("${allowed.origin}") String allowedOrigin) {
        this.allowedOrigin = allowedOrigin;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**").allowedOrigins(allowedOrigin);
    }
}
