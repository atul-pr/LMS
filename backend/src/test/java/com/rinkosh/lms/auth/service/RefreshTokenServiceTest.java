package com.rinkosh.lms.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rinkosh.lms.auth.config.JwtProperties;
import com.rinkosh.lms.auth.entity.RefreshToken;
import com.rinkosh.lms.auth.entity.Role;
import com.rinkosh.lms.auth.entity.RoleName;
import com.rinkosh.lms.auth.entity.User;
import com.rinkosh.lms.auth.exception.InvalidTokenException;
import com.rinkosh.lms.auth.repository.RefreshTokenRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-29T12:00:00Z");

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    private RefreshTokenService refreshTokenService;
    private User user;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        JwtProperties properties = new JwtProperties(
                "test-only-signing-secret-must-exceed-32-bytes",
                "rinkosh-lms",
                Duration.ofMinutes(15),
                Duration.ofDays(7)
        );
        refreshTokenService = new RefreshTokenService(refreshTokenRepository, properties, clock);

        Role role = new Role(RoleName.CUSTOMER, "Customer", NOW);
        user = new User("customer@rinkosh.test", "hashed", "Demo Customer", Set.of(role), NOW);
        ReflectionTestUtils.setField(user, "id", 10L);
    }

    @Test
    void issueTokenStoresOnlyHashWith7DayExpiry() {
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        RefreshTokenService.IssuedRefreshToken issued = refreshTokenService.issueToken(user);

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());

        RefreshToken saved = captor.getValue();
        assertThat(saved.getTokenHash()).isNotEqualTo(issued.rawToken());
        assertThat(saved.getTokenHash()).isEqualTo(TokenHashUtil.sha256Hex(issued.rawToken()));
        assertThat(saved.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
    }

    @Test
    void rotateTokenRevokesOldAndIssuesNewToken() {
        String oldRaw = "raw-refresh-token-1";
        RefreshToken stored = new RefreshToken(
                user,
                TokenHashUtil.sha256Hex(oldRaw),
                NOW.plus(Duration.ofDays(7)),
                NOW.minusSeconds(60)
        );
        when(refreshTokenRepository.findByTokenHash(TokenHashUtil.sha256Hex(oldRaw)))
                .thenReturn(Optional.of(stored));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        RefreshTokenService.RotatedRefreshToken rotated = refreshTokenService.rotateToken(oldRaw);

        assertThat(stored.isRevoked()).isTrue();
        assertThat(stored.getRevokedAt()).isEqualTo(NOW);
        assertThat(rotated.nextToken().rawToken()).isNotEqualTo(oldRaw);
    }

    @Test
    void reusingRevokedTokenRevokesAllUserTokensAndThrows() {
        String reusedRaw = "reused-refresh-token";
        RefreshToken revoked = new RefreshToken(
                user,
                TokenHashUtil.sha256Hex(reusedRaw),
                NOW.plus(Duration.ofDays(5)),
                NOW.minus(Duration.ofDays(2))
        );
        revoked.revoke(NOW.minusSeconds(30));

        when(refreshTokenRepository.findByTokenHash(TokenHashUtil.sha256Hex(reusedRaw)))
                .thenReturn(Optional.of(revoked));

        assertThatThrownBy(() -> refreshTokenService.rotateToken(reusedRaw))
                .isInstanceOf(InvalidTokenException.class);

        verify(refreshTokenRepository).revokeAllActiveByUserId(10L, NOW);
    }
}
