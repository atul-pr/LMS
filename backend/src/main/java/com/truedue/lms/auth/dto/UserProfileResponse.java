package com.truedue.lms.auth.dto;

import java.time.Instant;
import java.util.Set;

public record UserProfileResponse(
        Long id,
        String email,
        String fullName,
        String status,
        Set<String> roles,
        Instant createdAt
) {
}
