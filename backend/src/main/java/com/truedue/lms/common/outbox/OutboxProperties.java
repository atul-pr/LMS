package com.truedue.lms.common.outbox;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "truedue.outbox")
public record OutboxProperties(
        long publishFixedDelayMs,
        int batchSize,
        int maxRetries
) {

    public OutboxProperties {
        if (publishFixedDelayMs <= 0) {
            publishFixedDelayMs = 5000L;
        }
        if (batchSize <= 0) {
            batchSize = 20;
        }
        if (maxRetries <= 0) {
            maxRetries = 5;
        }
    }
}
