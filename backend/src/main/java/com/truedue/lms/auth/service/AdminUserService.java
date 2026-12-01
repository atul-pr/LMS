package com.truedue.lms.auth.service;

import com.truedue.lms.audit.service.AuditService;
import com.truedue.lms.auth.dto.AdminUserResponse;
import com.truedue.lms.auth.entity.Role;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.entity.User;
import com.truedue.lms.auth.entity.UserStatus;
import com.truedue.lms.auth.exception.ResourceNotFoundException;
import com.truedue.lms.auth.repository.RoleRepository;
import com.truedue.lms.auth.repository.UserRepository;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.common.exception.BadRequestException;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Provides ADMIN user directory queries, RBAC role assignments, and account status/unlock management.
 */
@Service
@RequiredArgsConstructor
public class AdminUserService {

    private static final String AUDIT_ENTITY_TYPE = "USER";
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "fullName", "email", "status", "createdAt");

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final AuditService auditService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PagedResponse<AdminUserResponse> listUsers(
            String searchQuery,
            RoleName roleFilter,
            Pageable pageable
    ) {
        Pageable sanitized = sanitizePageable(pageable);
        Specification<User> spec = Specification.where(null);

        if (searchQuery != null && !searchQuery.isBlank()) {
            String escaped = searchQuery.trim().toLowerCase()
                    .replace("\\", "\\\\")
                    .replace("%", "\\%")
                    .replace("_", "\\_");
            String pattern = "%" + escaped + "%";
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.get("fullName")), pattern, '\\'),
                    cb.like(cb.lower(root.get("email")), pattern, '\\')
            ));
        }

        if (roleFilter != null) {
            spec = spec.and((root, query, cb) -> {
                if (query != null) {
                    query.distinct(true);
                }
                Join<User, Role> roleJoin = root.join("roles", JoinType.INNER);
                return cb.equal(roleJoin.get("name"), roleFilter);
            });
        }

        Page<AdminUserResponse> page = userRepository.findAll(spec, sanitized)
                .map(AdminUserResponse::from);
        return PagedResponse.from(page);
    }

    @Transactional
    public AdminUserResponse updateUserRoles(
            Long targetUserId,
            Set<RoleName> requestedRoles,
            AuthPrincipal actor
    ) {
        if (requestedRoles == null || requestedRoles.isEmpty()) {
            throw new BadRequestException("EMPTY_ROLES", "At least one role must be assigned");
        }

        if (actor != null && actor.userId().equals(targetUserId) && !requestedRoles.contains(RoleName.ADMIN)) {
            throw new BadRequestException(
                    "SELF_DEMOTION_NOT_ALLOWED",
                    "Administrators cannot remove their own ADMIN role"
            );
        }

        User user = userRepository.findWithRolesById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + targetUserId));

        List<Role> foundRoles = roleRepository.findByNameIn(requestedRoles);
        if (foundRoles.size() != requestedRoles.size()) {
            throw new BadRequestException("INVALID_ROLE", "One or more requested roles do not exist");
        }

        List<String> oldRoles = user.getRoles().stream()
                .map(r -> r.getName().name())
                .sorted()
                .toList();
        List<String> newRoles = requestedRoles.stream()
                .map(Enum::name)
                .sorted()
                .toList();

        user.updateRoles(new LinkedHashSet<>(foundRoles), Instant.now(clock));
        User saved = userRepository.save(user);

        auditService.record(
                AUDIT_ENTITY_TYPE,
                saved.getId(),
                "USER_ROLES_UPDATED",
                Map.of("roles", oldRoles),
                Map.of("roles", newRoles)
        );
        return AdminUserResponse.from(saved);
    }

    @Transactional
    public AdminUserResponse updateUserStatus(
            Long targetUserId,
            UserStatus targetStatus,
            AuthPrincipal actor
    ) {
        if (targetStatus != UserStatus.ACTIVE && targetStatus != UserStatus.DISABLED) {
            throw new BadRequestException(
                    "INVALID_USER_STATUS",
                    "Target status must be ACTIVE (enable/unlock) or DISABLED"
            );
        }

        if (actor != null && actor.userId().equals(targetUserId) && targetStatus == UserStatus.DISABLED) {
            throw new BadRequestException(
                    "SELF_DISABLE_NOT_ALLOWED",
                    "Administrators cannot disable their own account"
            );
        }

        User user = userRepository.findWithRolesById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + targetUserId));

        Map<String, Object> oldSnapshot = statusSnapshot(user);
        user.applyAdminStatusChange(targetStatus, Instant.now(clock));
        User saved = userRepository.save(user);
        Map<String, Object> newSnapshot = statusSnapshot(saved);

        auditService.record(
                AUDIT_ENTITY_TYPE,
                saved.getId(),
                "USER_STATUS_UPDATED",
                oldSnapshot,
                newSnapshot
        );
        return AdminUserResponse.from(saved);
    }

    private Map<String, Object> statusSnapshot(User user) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("status", user.getStatus().name());
        map.put("failedLoginAttempts", user.getFailedLoginAttempts());
        map.put("lockedUntil", user.getLockedUntil() != null ? user.getLockedUntil().toString() : null);
        return map;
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
        Sort sort = pageable.getSort().isSorted() ? pageable.getSort() : Sort.by(Sort.Order.asc("id"));
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort);
    }
}
