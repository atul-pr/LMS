package com.truedue.lms.common.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persists domain outbox events inside the caller's active database transaction.
 */
@Service
@RequiredArgsConstructor
public class OutboxService {

    private static final String INSERT_SQL = """
            INSERT INTO outbox_events (
                event_type,
                aggregate_id,
                payload,
                status,
                retry_count,
                created_at
            ) VALUES (?, ?, ?, ?, 0, ?)
            """;

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Transactional(propagation = Propagation.REQUIRED)
    public void enqueue(String eventType, Object aggregateId, Object payload) {
        if (eventType == null || eventType.isBlank()) {
            throw new IllegalArgumentException("Outbox eventType must not be blank");
        }
        Objects.requireNonNull(aggregateId, "Outbox aggregateId must not be null");
        String aggregateIdText = String.valueOf(aggregateId);
        if (aggregateIdText.isBlank()) {
            throw new IllegalArgumentException("Outbox aggregateId must not be blank");
        }

        String payloadJson = serializePayload(payload);
        Timestamp createdAt = Timestamp.from(Instant.now(clock));

        jdbcTemplate.update(INSERT_SQL, ps -> {
            ps.setString(1, eventType);
            ps.setString(2, aggregateIdText);
            bindJsonPayload(ps, 3, payloadJson);
            ps.setString(4, OutboxStatus.PENDING.name());
            ps.setTimestamp(5, createdAt);
        });
    }

    private void bindJsonPayload(PreparedStatement ps, int index, String payloadJson)
            throws SQLException {
        String dbProduct = ps.getConnection().getMetaData().getDatabaseProductName();
        if (dbProduct != null && dbProduct.toLowerCase(Locale.ROOT).contains("postgresql")) {
            ps.setObject(index, payloadJson, Types.OTHER);
        } else {
            ps.setString(index, payloadJson);
        }
    }

    private String serializePayload(Object payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize outbox payload", ex);
        }
    }
}
