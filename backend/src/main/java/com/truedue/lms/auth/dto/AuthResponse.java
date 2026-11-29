package com.truedue.lms.auth.dto;

import java.time.Instant;

public record AuthResponse(
        String tokenType,
        String accessToken,
        Instant accessTokenExpiresAt,
        String refreshToken,
        Instant refreshTokenExpiresAt,
        UserProfileResponse user
) {
    public static AuthResponse bearer(
            String accessToken,
            Instant accessTokenExpiresAt,
            String refreshToken,
            Instant refreshTokenExpiresAt,
            UserProfileResponse user
    ) {
        return new AuthResponse("Bearer", accessToken, accessTokenExpiresAt, refreshToken, refreshTokenExpiresAt, user);
    }
}
