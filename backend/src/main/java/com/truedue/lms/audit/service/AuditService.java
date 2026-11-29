package com.truedue.lms.audit.service;

import com.truedue.lms.audit.dto.AuditLogResponse;
import com.truedue.lms.audit.entity.AuditLog;
import com.truedue.lms.audit.repository.AuditLogRepository;
import com.truedue.lms.auth.security.AuthPrincipal;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records audit trail entries inside the caller's transaction so failed operations roll back cleanly.
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogRepository auditLogRepository;
    private final Clock clock;

    @Transactional(propagation = Propagation.REQUIRED)
    public AuditLogResponse record(
            String entityType,
            Long entityId,
            String action,
            Object oldValue,
            Object newValue
    ) {
        Long actorUserId = resolveActorUserId();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("oldValue", oldValue);
        details.put("newValue", newValue);

        AuditLog entry = new AuditLog(
                actorUserId,
                entityType,
                entityId,
                action,
                details,
                Instant.now(clock)
        );
        return AuditLogResponse.from(auditLogRepository.save(entry));
    }

    @Transactional(readOnly = true)
    public List<AuditLogResponse> getHistory(String entityType, Long entityId) {
        return auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtAscIdAsc(entityType, entityId)
                .stream()
                .map(AuditLogResponse::from)
                .toList();
    }

    private Long resolveActorUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        if (authentication.getPrincipal() instanceof AuthPrincipal principal) {
            return principal.userId();
        }
        return null;
    }
}
