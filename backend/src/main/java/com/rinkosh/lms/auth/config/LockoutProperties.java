package com.rinkosh.lms.auth.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "rinkosh.security.lockout")
public record LockoutProperties(
        int maxAttempts,
        Duration duration
) {
}
