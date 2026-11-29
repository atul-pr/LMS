package com.truedue.lms.auth.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "truedue.security.lockout")
public record LockoutProperties(
        int maxAttempts,
        Duration duration
) {
}
