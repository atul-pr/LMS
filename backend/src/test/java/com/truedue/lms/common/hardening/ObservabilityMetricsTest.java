package com.truedue.lms.common.hardening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.truedue.lms.auth.config.LockoutProperties;
import com.truedue.lms.auth.dto.LoginRequest;
import com.truedue.lms.auth.entity.Role;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.entity.User;
import com.truedue.lms.auth.exception.AccountLockedException;
import com.truedue.lms.auth.repository.RoleRepository;
import com.truedue.lms.auth.repository.UserRepository;
import com.truedue.lms.auth.service.AuthService;
import com.truedue.lms.auth.service.JwtService;
import com.truedue.lms.auth.service.RefreshTokenService;
import com.truedue.lms.common.ratelimit.InMemoryRateLimiterService;
import com.truedue.lms.common.ratelimit.RateLimitProperties;
import com.truedue.lms.common.ratelimit.RateLimitingFilter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.servlet.FilterChain;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;

class ObservabilityMetricsTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-01T00:00:00Z");

    @Test
    void recordsLockoutAndRateLimitCountersInMeterRegistry() throws Exception {
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

        UserRepository userRepo = mock(UserRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        Role role = new Role(RoleName.CUSTOMER, "Customer", FIXED_NOW);
        User user = new User("locked@truedue.test", "hash", "Locked User", Set.of(role), FIXED_NOW);
        when(userRepo.findByEmailIgnoreCase("locked@truedue.test")).thenReturn(Optional.of(user));
        when(encoder.matches("wrong", "hash")).thenReturn(false);

        AuthService authService = new AuthService(
                userRepo,
                mock(RoleRepository.class),
                encoder,
                mock(JwtService.class),
                mock(RefreshTokenService.class),
                new LockoutProperties(1, Duration.ofMinutes(15)),
                fixedClock
        );
        authService.setMeterRegistry(meterRegistry);

        assertThatThrownBy(() -> authService.login(new LoginRequest("locked@truedue.test", "wrong")))
                .isInstanceOf(AccountLockedException.class);
        assertThat(meterRegistry.get("truedue.auth.lockouts.total")
                .tag("reason", "threshold_exceeded")
                .counter()
                .count()).isEqualTo(1.0);

        ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        RateLimitingFilter filter = new RateLimitingFilter(
                new InMemoryRateLimiterService(),
                new RateLimitProperties(1, Duration.ofMinutes(1), 5, Duration.ofMinutes(1)),
                objectMapper,
                fixedClock,
                meterRegistry
        );
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletRequest req1 = new MockHttpServletRequest("POST", "/api/auth/login");
        req1.setRemoteAddr("10.0.0.1");
        filter.doFilter(req1, new MockHttpServletResponse(), chain);

        MockHttpServletRequest req2 = new MockHttpServletRequest("POST", "/api/auth/login");
        req2.setRemoteAddr("10.0.0.1");
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        filter.doFilter(req2, res2, chain);

        assertThat(res2.getStatus()).isEqualTo(429);
        assertThat(meterRegistry.get("truedue.rate_limit.rejected.total")
                .tag("endpoint", "auth")
                .counter()
                .count()).isEqualTo(1.0);
    }
}
