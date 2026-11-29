package com.rinkosh.lms.auth.service;

import com.rinkosh.lms.auth.config.JwtProperties;
import com.rinkosh.lms.auth.entity.RefreshToken;
import com.rinkosh.lms.auth.entity.User;
import com.rinkosh.lms.auth.exception.InvalidTokenException;
import com.rinkosh.lms.auth.repository.RefreshTokenRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtProperties jwtProperties;
    private final Clock clock;

    @Transactional
    public IssuedRefreshToken issueToken(User user) {
        Instant now = Instant.now(clock);
        Instant expiresAt = now.plus(jwtProperties.refreshTokenExpiration());
        String rawToken = TokenHashUtil.generateOpaqueToken();
        String tokenHash = TokenHashUtil.sha256Hex(rawToken);

        RefreshToken entity = new RefreshToken(user, tokenHash, expiresAt, now);
        refreshTokenRepository.save(entity);
        return new IssuedRefreshToken(rawToken, expiresAt);
    }

    @Transactional(noRollbackFor = InvalidTokenException.class)
    public RotatedRefreshToken rotateToken(String rawRefreshToken) {
        Instant now = Instant.now(clock);
        String tokenHash = TokenHashUtil.sha256Hex(rawRefreshToken);

        RefreshToken existing = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new InvalidTokenException("Invalid refresh token"));

        if (existing.isRevoked()) {
            // Reuse of a rotated/revoked token indicates potential theft; revoke all active sessions for the user.
            refreshTokenRepository.revokeAllActiveByUserId(existing.getUser().getId(), now);
            throw new InvalidTokenException("Refresh token has already been used or revoked");
        }

        if (existing.isExpired(now)) {
            existing.revoke(now);
            refreshTokenRepository.save(existing);
            throw new InvalidTokenException("Refresh token has expired");
        }

        existing.revoke(now);
        refreshTokenRepository.save(existing);

        IssuedRefreshToken nextToken = issueToken(existing.getUser());
        return new RotatedRefreshToken(existing.getUser(), nextToken);
    }

    @Transactional
    public void revokeToken(String rawRefreshToken) {
        Instant now = Instant.now(clock);
        String tokenHash = TokenHashUtil.sha256Hex(rawRefreshToken);
        refreshTokenRepository.findByTokenHash(tokenHash).ifPresent(token -> {
            if (!token.isRevoked()) {
                token.revoke(now);
                refreshTokenRepository.save(token);
            }
        });
    }

    public record IssuedRefreshToken(String rawToken, Instant expiresAt) {
    }

    public record RotatedRefreshToken(User user, IssuedRefreshToken nextToken) {
    }
}
