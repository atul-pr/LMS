package com.truedue.lms.common.outbox;

import java.time.Instant;

public record OutboxEvent(
        Long id,
        String eventType,
        String aggregateId,
        String payload,
        OutboxStatus status,
        int retryCount,
        Instant createdAt,
        Instant processedAt
) {
}
