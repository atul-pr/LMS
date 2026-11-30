package com.truedue.lms.common.outbox;

import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.common.exception.ConflictException;
import com.truedue.lms.common.exception.NotFoundException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Administrative service for inspecting and requeueing dead-lettered FAILED outbox events.
 */
@Service
@RequiredArgsConstructor
public class OutboxAdminService {

    private static final int MAX_LIMIT = 100;

    private static final String SELECT_FAILED_SQL = """
            SELECT id, event_type, aggregate_id, payload, status, retry_count, created_at, processed_at
            FROM outbox_events
            WHERE status = 'FAILED'
            ORDER BY processed_at DESC NULLS LAST, id DESC
            LIMIT ?
            """;

    private static final String SELECT_BY_ID_SQL = """
            SELECT id, event_type, aggregate_id, payload, status, retry_count, created_at, processed_at
            FROM outbox_events
            WHERE id = ?
            """;

    private static final String REQUEUE_SQL = """
            UPDATE outbox_events
            SET status = 'PENDING',
                retry_count = 0,
                processed_at = NULL
            WHERE id = ? AND status = 'FAILED'
            """;

    private final JdbcTemplate jdbcTemplate;

    @Transactional(readOnly = true)
    public List<OutboxEvent> listFailedEvents(int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new BadRequestException("INVALID_LIMIT", "Limit must be between 1 and " + MAX_LIMIT);
        }
        return jdbcTemplate.query(SELECT_FAILED_SQL, ps -> ps.setInt(1, limit), this::mapRow);
    }

    @Transactional
    public OutboxEvent retryFailedEvent(Long id) {
        List<OutboxEvent> found = jdbcTemplate.query(SELECT_BY_ID_SQL, ps -> ps.setLong(1, id), this::mapRow);
        if (found.isEmpty()) {
            throw new NotFoundException("Outbox event not found: " + id);
        }

        OutboxEvent current = found.get(0);
        if (current.status() != OutboxStatus.FAILED) {
            throw new ConflictException(
                    "OUTBOX_EVENT_NOT_FAILED",
                    "Only FAILED outbox events can be retried; current status is " + current.status()
            );
        }

        int updated = jdbcTemplate.update(REQUEUE_SQL, id);
        if (updated == 0) {
            throw new ConflictException("OUTBOX_RETRY_CONFLICT", "Outbox event status changed concurrently");
        }

        List<OutboxEvent> refreshed = jdbcTemplate.query(SELECT_BY_ID_SQL, ps -> ps.setLong(1, id), this::mapRow);
        return refreshed.get(0);
    }

    private OutboxEvent mapRow(ResultSet rs, int rowNum) throws SQLException {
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
}
