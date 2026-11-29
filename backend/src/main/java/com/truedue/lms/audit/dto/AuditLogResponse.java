package com.truedue.lms.audit.dto;

import com.truedue.lms.audit.entity.AuditLog;
import java.time.Instant;
import java.util.Map;

public record AuditLogResponse(
        Long id,
        Long actorUserId,
        String entityType,
        Long entityId,
        String action,
        Object oldValue,
        Object newValue,
        Instant createdAt
) {

    public static AuditLogResponse from(AuditLog entry) {
        Map<String, Object> details = entry.getDetails();
        Object oldValue = details != null ? details.get("oldValue") : null;
        Object newValue = details != null ? details.get("newValue") : null;
        return new AuditLogResponse(
                entry.getId(),
                entry.getActorUserId(),
                entry.getEntityType(),
                entry.getEntityId(),
                entry.getAction(),
                oldValue,
                newValue,
                entry.getCreatedAt()
        );
    }
}
