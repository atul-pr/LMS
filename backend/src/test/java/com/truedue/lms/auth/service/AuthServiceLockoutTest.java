package com.truedue.lms.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.truedue.lms.auth.config.JwtProperties;
import com.truedue.lms.auth.config.LockoutProperties;
import com.truedue.lms.auth.dto.AuthResponse;
import com.truedue.lms.auth.dto.LoginRequest;
import com.truedue.lms.auth.dto.RegisterRequest;
import com.truedue.lms.auth.entity.Role;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.entity.User;
import com.truedue.lms.auth.entity.UserStatus;
import com.truedue.lms.auth.exception.AccountLockedException;
import com.truedue.lms.auth.repository.RoleRepository;
import com.truedue.lms.auth.repository.UserRepository;
import com.truedue.lms.common.exception.ConflictException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AuthServiceLockoutTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private RefreshTokenService refreshTokenService;

    private AtomicReference<Instant> currentInstant;
    private AuthService authService;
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

        PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
        JwtProperties jwtProperties = new JwtProperties(
                "test-only-signing-secret-must-exceed-32-bytes",
                "truedue-lms",
                Duration.ofMinutes(15),
                Duration.ofDays(7)
        );
        JwtService jwtService = new JwtService(jwtProperties, mutableClock);
        LockoutProperties lockoutProperties = new LockoutProperties(5, Duration.ofMinutes(15));

        authService = new AuthService(
                userRepository,
                roleRepository,
                passwordEncoder,
                jwtService,
                refreshTokenService,
                lockoutProperties,
                mutableClock
        );

        Role role = new Role(RoleName.CUSTOMER, "Customer", currentInstant.get());
        user = new User(
                "customer@truedue.test",
                passwordEncoder.encode("CorrectPass#2026"),
                "Demo Customer",
                Set.of(role),
                currentInstant.get()
        );
        ReflectionTestUtils.setField(user, "id", 1L);
    }

    @Test
    void locksAccountFor15MinutesAfter5FailedLoginsAndUnlocksAfterExpiry() {
        when(userRepository.findByEmailIgnoreCase("customer@truedue.test")).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        LoginRequest wrongPassword = new LoginRequest("customer@truedue.test", "WrongPass#999");

        for (int i = 1; i <= 4; i++) {
            assertThatThrownBy(() -> authService.login(wrongPassword))
                    .isInstanceOf(BadCredentialsException.class);
            assertThat(user.getFailedLoginAttempts()).isEqualTo(i);
            assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        }

        // 5th attempt triggers 15-minute lockout
        assertThatThrownBy(() -> authService.login(wrongPassword))
                .isInstanceOf(AccountLockedException.class);
        assertThat(user.getStatus()).isEqualTo(UserStatus.LOCKED);
        assertThat(user.getLockedUntil()).isEqualTo(Instant.parse("2026-11-29T12:15:00Z"));

        // Even with the right password during lockout, login must be rejected
        LoginRequest correctPassword = new LoginRequest("customer@truedue.test", "CorrectPass#2026");
        currentInstant.set(Instant.parse("2026-11-29T12:10:00Z"));
        assertThatThrownBy(() -> authService.login(correctPassword))
                .isInstanceOf(AccountLockedException.class);

        // Once 15 minutes have elapsed, valid login succeeds and resets counters
        currentInstant.set(Instant.parse("2026-11-29T12:15:01Z"));
        when(refreshTokenService.issueToken(user)).thenReturn(
                new RefreshTokenService.IssuedRefreshToken("opaque-refresh", Instant.parse("2026-12-06T12:15:01Z"))
        );

        AuthResponse response = authService.login(correctPassword);
        assertThat(response.accessToken()).isNotBlank();
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getFailedLoginAttempts()).isZero();
        assertThat(user.getLockedUntil()).isNull();
    }

    @Test
    void registersNewCustomerAndRejectsDuplicateEmail() {
        Role customerRole = new Role(RoleName.CUSTOMER, "Customer", currentInstant.get());
        when(userRepository.existsByEmailIgnoreCase("new.user@truedue.test")).thenReturn(false);
        when(roleRepository.findByName(RoleName.CUSTOMER)).thenReturn(Optional.of(customerRole));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 88L);
            return saved;
        });
        when(refreshTokenService.issueToken(any(User.class))).thenReturn(
                new RefreshTokenService.IssuedRefreshToken("reg-refresh", Instant.parse("2026-12-06T12:00:00Z"))
        );

        AuthResponse response = authService.register(new RegisterRequest(
                "  New Customer  ",
                "  New.User@TrueDue.test ",
                "SecurePass!2026"
        ));

        assertThat(response.accessToken()).isNotBlank();
        assertThat(response.user().email()).isEqualTo("new.user@truedue.test");
        assertThat(response.user().roles()).containsExactly("CUSTOMER");

        when(userRepository.existsByEmailIgnoreCase("new.user@truedue.test")).thenReturn(true);
        assertThatThrownBy(() -> authService.register(new RegisterRequest(
                "Dup",
                "new.user@truedue.test",
                "SecurePass!2026"
        ))).isInstanceOf(ConflictException.class);
    }
}
