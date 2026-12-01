package com.truedue.lms.audit.service;

import com.truedue.lms.audit.dto.AuditLogResponse;
import com.truedue.lms.audit.entity.AuditLog;
import com.truedue.lms.audit.repository.AuditLogRepository;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.common.exception.BadRequestException;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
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

    private static final Set<String> ALLOWED_SORT_FIELDS =
            Set.of("id", "createdAt", "entityType", "action", "actorUserId");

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

    @Transactional(readOnly = true)
    public PagedResponse<AuditLogResponse> listAuditLogs(
            String entityType,
            String action,
            Long actorUserId,
            Pageable pageable
    ) {
        Pageable sanitized = sanitizePageable(pageable);
        Specification<AuditLog> spec = Specification.where(null);

        if (entityType != null && !entityType.isBlank()) {
            String normalizedEntity = entityType.trim().toUpperCase();
            spec = spec.and((root, query, cb) -> cb.equal(cb.upper(root.get("entityType")), normalizedEntity));
        }

        if (action != null && !action.isBlank()) {
            String normalizedAction = action.trim().toUpperCase();
            spec = spec.and((root, query, cb) -> cb.equal(cb.upper(root.get("action")), normalizedAction));
        }

        if (actorUserId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("actorUserId"), actorUserId));
        }

        Page<AuditLogResponse> page = auditLogRepository.findAll(spec, sanitized)
                .map(AuditLogResponse::from);
        return PagedResponse.from(page);
    }

    private Pageable sanitizePageable(Pageable pageable) {
        if (pageable.getPageSize() > 100) {
            throw new BadRequestException("INVALID_PAGE_SIZE", "Page size must not exceed 100");
        }
        pageable.getSort().forEach(order -> {
            if (!ALLOWED_SORT_FIELDS.contains(order.getProperty())) {
                throw new BadRequestException("INVALID_SORT_FIELD", "Unsupported sort field: " + order.getProperty());
            }
        });
        Sort sort = pageable.getSort().isSorted()
                ? pageable.getSort()
                : Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort);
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
