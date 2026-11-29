package com.rinkosh.lms.auth.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "rinkosh.cors")
public record CorsProperties(
        List<String> allowedOrigins
) {
}
