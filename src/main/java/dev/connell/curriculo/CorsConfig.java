package dev.connell.curriculo;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

/**
 * Browsers may call the API from the site's own address only; a request from any other origin gets a
 * 403. This doesn't stop clients that aren't browsers, so it is not a spending limit.
 */
@Configuration
class CorsConfig {

    // A filter, not a Spring MVC mapping, so that responses sent before Spring MVC have the headers too.
    @Bean
    FilterRegistrationBean<CorsFilter> corsFilter(@Value("${allowed.origin}") String allowedOrigin) {
        var cors = new CorsConfiguration();
        cors.setAllowedOrigins(List.of(allowedOrigin));
        cors.applyPermitDefaultValues();
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cors);
        var registration = new FilterRegistrationBean<>(new CorsFilter(source));
        registration.setOrder(BodyLimitFilter.ORDER - 1);
        return registration;
    }
}
