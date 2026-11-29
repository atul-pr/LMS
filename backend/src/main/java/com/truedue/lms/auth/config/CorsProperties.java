package com.truedue.lms.auth.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "truedue.cors")
public record CorsProperties(
        List<String> allowedOrigins
) {
}
