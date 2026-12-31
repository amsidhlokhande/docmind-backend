package com.amsidh.mvc.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * Configures CORS safely from {@link AppProperties.CorsProperties}.
 * Never enables {@code allowCredentials(true)} when wildcard origin {@code *} is present.
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
@EnableConfigurationProperties(AppProperties.class)
public class WebCorsConfig implements WebMvcConfigurer {

    private static final String WILDCARD = "*";
    private static final List<String> DEFAULT_METHODS = List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS");
    private static final List<String> DEFAULT_HEADERS = List.of(WILDCARD);

    private final AppProperties appProperties;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        AppProperties.CorsProperties cors = appProperties.getCors();
        List<String> origins = cors.getAllowedOriginsList();
        List<String> methods = cors.getAllowedMethodsList();
        List<String> headers = cors.getAllowedHeadersList();

        if (origins.isEmpty()) {
            log.warn("No CORS allowed origins configured; cross-origin requests will not be allowed.");
            return;
        }

        CorsRegistration registration = registry.addMapping("/**")
                .allowedMethods((methods.isEmpty() ? DEFAULT_METHODS : methods).toArray(String[]::new))
                .allowedHeaders((headers.isEmpty() ? DEFAULT_HEADERS : headers).toArray(String[]::new))
                .exposedHeaders("X-Trace-Id")
                .maxAge(cors.getMaxAgeSeconds());

        boolean containsWildcard = origins.contains(WILDCARD);
        if (containsWildcard) {
            if (cors.isAllowCredentials()) {
                log.warn("CORS allowCredentials=true is incompatible with wildcard origin '*'; forcing allowCredentials=false.");
            }
            registration.allowedOrigins(WILDCARD).allowCredentials(false);
        } else {
            registration.allowedOrigins(origins.toArray(String[]::new))
                    .allowCredentials(cors.isAllowCredentials());
        }
    }
}
