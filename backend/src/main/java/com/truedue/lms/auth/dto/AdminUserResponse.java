package com.truedue.lms.auth.dto;

import com.truedue.lms.auth.entity.User;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

public record AdminUserResponse(
        Long id,
        String fullName,
        String email,
        String status,
        Set<String> roles,
        int failedLoginAttempts,
        Instant lockedUntil,
        Instant createdAt
) {

    public static AdminUserResponse from(User user) {
        Set<String> sortedRoles = user.getRoles().stream()
                .map(role -> role.getName().name())
                .sorted()
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return new AdminUserResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getStatus().name(),
                sortedRoles,
                user.getFailedLoginAttempts(),
                user.getLockedUntil(),
                user.getCreatedAt()
        );
    }
}
