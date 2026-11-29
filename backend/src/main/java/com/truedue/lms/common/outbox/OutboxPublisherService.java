package com.truedue.lms.common.outbox;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Claims pending outbox events with FOR UPDATE SKIP LOCKED in small batches so multiple
 * application instances can publish events concurrently without duplicate delivery.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OutboxPublisherService {

    private static final String SELECT_PENDING_SKIP_LOCKED_SQL = """
            SELECT
                id,
                event_type,
                aggregate_id,
                payload,
                status,
                retry_count,
                created_at,
                processed_at
            FROM outbox_events
            WHERE status = 'PENDING'
            ORDER BY created_at ASC, id ASC
            LIMIT ?
            FOR UPDATE SKIP LOCKED
            """;

    private static final String MARK_DONE_SQL = """
            UPDATE outbox_events
            SET status = 'DONE',
                processed_at = ?
            WHERE id = ?
            """;

    private static final String MARK_RETRY_SQL = """
            UPDATE outbox_events
            SET retry_count = ?
            WHERE id = ?
            """;

    private static final String MARK_FAILED_SQL = """
            UPDATE outbox_events
            SET status = 'FAILED',
                retry_count = ?,
                processed_at = ?
            WHERE id = ?
            """;

    private final JdbcTemplate jdbcTemplate;
    private final List<OutboxEventHandler> handlers;
    private final OutboxProperties outboxProperties;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${truedue.outbox.publish-fixed-delay-ms:5000}")
    public void publishScheduled() {
        publishPendingBatch();
    }

    /**
     * Claims up to {@code batchSize} locked pending rows and dispatches them cleanly.
     */
    @Transactional
    public PublishBatchResult publishPendingBatch() {
        List<OutboxEvent> batch = jdbcTemplate.query(
                SELECT_PENDING_SKIP_LOCKED_SQL,
                ps -> ps.setInt(1, outboxProperties.batchSize()),
                (rs, rowNum) -> {
                    Timestamp createdTs = rs.getTimestamp("created_at");
                    Timestamp processedTs = rs.getTimestamp("processed_at");
                    return new OutboxEvent(
                            rs.getLong("id"),
                            rs.getString("event_type"),
                            rs.getString("aggregate_id"),
                            rs.getString("payload"),
                            OutboxStatus.valueOf(rs.getString("status")),
                            rs.getInt("retry_count"),
                            createdTs != null ? createdTs.toInstant() : null,
                            processedTs != null ? processedTs.toInstant() : null
                    );
                }
        );

        int succeeded = 0;
        int retried = 0;
        int failed = 0;
        Instant now = Instant.now(clock);
        Timestamp nowTs = Timestamp.from(now);

        for (OutboxEvent event : batch) {
            try {
                dispatch(event);
                jdbcTemplate.update(MARK_DONE_SQL, nowTs, event.id());
                succeeded++;
            } catch (Exception ex) {
                int nextRetryCount = event.retryCount() + 1;
                if (nextRetryCount >= outboxProperties.maxRetries()) {
                    jdbcTemplate.update(MARK_FAILED_SQL, nextRetryCount, nowTs, event.id());
                    failed++;
                    log.error(
                            "Outbox event permanently failed after {} attempts: id={}, type={}",
                            nextRetryCount, event.id(), event.eventType(), ex
                    );
                } else {
                    jdbcTemplate.update(MARK_RETRY_SQL, nextRetryCount, event.id());
                    retried++;
                    log.warn(
                            "Outbox event delivery failed (attempt {}/{}): id={}, type={}",
                            nextRetryCount, outboxProperties.maxRetries(), event.id(), event.eventType(), ex
                    );
                }
            }
        }

        return new PublishBatchResult(batch.size(), succeeded, retried, failed);
    }

    private void dispatch(OutboxEvent event) {
        OutboxEventHandler handler = handlers.stream()
                .filter(candidate -> candidate.supports(event.eventType()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "No OutboxEventHandler registered for event type: " + event.eventType()
                ));
        handler.handle(event);
    }

    public record PublishBatchResult(int claimed, int succeeded, int retried, int failed) {
    }
}
