package com.truedue.lms.common.outbox;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

@ConfigurationProperties(prefix = "truedue.notifications")
public record NotificationMailProperties(
        boolean emailEnabled,
        String fromAddress,
        String fallbackToAddress
) {

    @ConstructorBinding
    public NotificationMailProperties {
        if (fromAddress == null || fromAddress.isBlank()) {
            fromAddress = "no-reply@truedue.local";
        }
        if (fallbackToAddress != null && fallbackToAddress.isBlank()) {
            fallbackToAddress = null;
        }
    }

    public static NotificationMailProperties disabledDefaults() {
        return new NotificationMailProperties(false, "no-reply@truedue.local", null);
    }
}
