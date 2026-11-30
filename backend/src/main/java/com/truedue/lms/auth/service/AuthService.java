package com.truedue.lms.auth.service;

import com.truedue.lms.auth.config.LockoutProperties;
import com.truedue.lms.auth.dto.AuthResponse;
import com.truedue.lms.auth.dto.LoginRequest;
import com.truedue.lms.auth.dto.LogoutRequest;
import com.truedue.lms.auth.dto.RefreshRequest;
import com.truedue.lms.auth.dto.RegisterRequest;
import com.truedue.lms.auth.dto.UserProfileResponse;
import com.truedue.lms.auth.entity.Role;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.entity.User;
import com.truedue.lms.auth.exception.AccountLockedException;
import com.truedue.lms.auth.exception.InvalidTokenException;
import com.truedue.lms.auth.exception.ResourceNotFoundException;
import com.truedue.lms.auth.repository.RoleRepository;
import com.truedue.lms.auth.repository.UserRepository;
import com.truedue.lms.auth.service.JwtService.IssuedAccessToken;
import com.truedue.lms.auth.service.RefreshTokenService.IssuedRefreshToken;
import com.truedue.lms.auth.service.RefreshTokenService.RotatedRefreshToken;
import com.truedue.lms.common.exception.ConflictException;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final LockoutProperties lockoutProperties;
    private final Clock clock;
    private MeterRegistry meterRegistry;

    @Autowired(required = false)
    public void setMeterRegistry(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        Instant now = Instant.now(clock);
        String normalizedEmail = request.email().trim().toLowerCase();

        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException(
                    "EMAIL_ALREADY_REGISTERED",
                    "An account with this email is already registered"
            );
        }

        Role customerRole = roleRepository.findByName(RoleName.CUSTOMER)
                .orElseThrow(() -> new IllegalStateException("Required CUSTOMER role is not seeded"));

        User user = new User(
                normalizedEmail,
                passwordEncoder.encode(request.password()),
                request.fullName().trim(),
                Set.of(customerRole),
                now
        );
        User saved = userRepository.save(user);

        IssuedAccessToken accessToken = jwtService.generateAccessToken(saved);
        IssuedRefreshToken refreshToken = refreshTokenService.issueToken(saved);
        return AuthResponse.bearer(
                accessToken.token(),
                accessToken.expiresAt(),
                refreshToken.rawToken(),
                refreshToken.expiresAt(),
                toProfile(saved)
        );
    }

    @Transactional(noRollbackFor = {BadCredentialsException.class, AccountLockedException.class, DisabledException.class})
    public AuthResponse login(LoginRequest request) {
        Instant now = Instant.now(clock);
        String normalizedEmail = request.email().trim().toLowerCase();

        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new BadCredentialsException("Invalid email or password"));

        if (user.isDisabled()) {
            throw new DisabledException("User account is disabled");
        }

        if (user.isCurrentlyLocked(now)) {
            recordLockoutMetric("already_locked");
            throw new AccountLockedException("Account is temporarily locked due to failed login attempts");
        }

        user.unlockIfExpired(now);

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            boolean lockedNow = user.recordFailedLogin(
                    now,
                    lockoutProperties.maxAttempts(),
                    lockoutProperties.duration()
            );
            userRepository.save(user);
            if (lockedNow) {
                recordLockoutMetric("threshold_exceeded");
                throw new AccountLockedException("Account locked after too many failed login attempts");
            }
            throw new BadCredentialsException("Invalid email or password");
        }

        user.resetFailedLogins(now);
        userRepository.save(user);

        IssuedAccessToken accessToken = jwtService.generateAccessToken(user);
        IssuedRefreshToken refreshToken = refreshTokenService.issueToken(user);
        return AuthResponse.bearer(
                accessToken.token(),
                accessToken.expiresAt(),
                refreshToken.rawToken(),
                refreshToken.expiresAt(),
                toProfile(user)
        );
    }

    @Transactional(noRollbackFor = InvalidTokenException.class)
    public AuthResponse refresh(RefreshRequest request) {
        RotatedRefreshToken rotated = refreshTokenService.rotateToken(request.refreshToken());
        User user = rotated.user();
        Instant now = Instant.now(clock);

        if (user.isDisabled()) {
            throw new DisabledException("User account is disabled");
        }
        if (user.isCurrentlyLocked(now)) {
            throw new AccountLockedException("Account is temporarily locked");
        }

        IssuedAccessToken accessToken = jwtService.generateAccessToken(user);
        return AuthResponse.bearer(
                accessToken.token(),
                accessToken.expiresAt(),
                rotated.nextToken().rawToken(),
                rotated.nextToken().expiresAt(),
                toProfile(user)
        );
    }

    @Transactional
    public void logout(LogoutRequest request) {
        refreshTokenService.revokeToken(request.refreshToken());
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getCurrentUser(Long userId) {
        User user = userRepository.findWithRolesById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user not found"));
        return toProfile(user);
    }

    private UserProfileResponse toProfile(User user) {
        Set<String> roles = user.getRoles().stream()
                .map(role -> role.getName().name())
                .collect(Collectors.toUnmodifiableSet());
        return new UserProfileResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getStatus().name(),
                roles,
                user.getCreatedAt()
        );
    }

    private void recordLockoutMetric(String reason) {
        if (meterRegistry != null) {
            meterRegistry.counter("truedue.auth.lockouts.total", "reason", reason).increment();
        }
    }
}
