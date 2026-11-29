package com.rinkosh.lms.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rinkosh.lms.auth.config.JwtProperties;
import com.rinkosh.lms.auth.entity.Role;
import com.rinkosh.lms.auth.entity.RoleName;
import com.rinkosh.lms.auth.entity.User;
import com.rinkosh.lms.auth.exception.InvalidTokenException;
import com.rinkosh.lms.auth.security.AuthPrincipal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class JwtServiceTest {

    private static final String TEST_SECRET = "test-only-signing-secret-must-exceed-32-bytes";

    private AtomicReference<Instant> currentInstant;
    private JwtService jwtService;
    private User user;

    @BeforeEach
    void setUp() {
        currentInstant = new AtomicReference<>(Instant.parse("2026-11-29T12:00:00Z"));
        Clock mutableClock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return currentInstant.get();
            }
        };

        JwtProperties properties = new JwtProperties(
                TEST_SECRET,
                "rinkosh-lms",
                Duration.ofMinutes(15),
                Duration.ofDays(7)
        );
        jwtService = new JwtService(properties, mutableClock);

        Role role = new Role(RoleName.CUSTOMER, "Customer", currentInstant.get());
        user = new User("customer@rinkosh.test", "hashed", "Demo Customer", Set.of(role), currentInstant.get());
        ReflectionTestUtils.setField(user, "id", 42L);
    }

    @Test
    void generateAndParseTokenExtractsIdentityAndRoles() {
        JwtService.IssuedAccessToken issued = jwtService.generateAccessToken(user);

        assertThat(issued.expiresAt()).isEqualTo(Instant.parse("2026-11-29T12:15:00Z"));

        AuthPrincipal principal = jwtService.parseAndValidate(issued.token());
        assertThat(principal.userId()).isEqualTo(42L);
        assertThat(principal.email()).isEqualTo("customer@rinkosh.test");
        assertThat(principal.roles()).containsExactly("CUSTOMER");
    }

    @Test
    void expiredTokenIsRejectedAfter15Minutes() {
        JwtService.IssuedAccessToken issued = jwtService.generateAccessToken(user);

        currentInstant.set(Instant.parse("2026-11-29T12:15:01Z"));

        assertThatThrownBy(() -> jwtService.parseAndValidate(issued.token()))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageContaining("Invalid or expired");
    }

    @Test
    void tamperedTokenIsRejected() {
        JwtService.IssuedAccessToken issued = jwtService.generateAccessToken(user);
        String tampered = issued.token().substring(0, issued.token().length() - 4) + "abcd";

        assertThatThrownBy(() -> jwtService.parseAndValidate(tampered))
                .isInstanceOf(InvalidTokenException.class);
    }
}
