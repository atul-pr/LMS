package com.truedue.lms.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 255)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status = UserStatus.ACTIVE;

    @Column(name = "failed_login_attempts", nullable = false)
    private int failedLoginAttempts;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "user_roles",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    private Set<Role> roles = new HashSet<>();

    public User(String email, String passwordHash, String fullName, Set<Role> roles, Instant now) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.status = UserStatus.ACTIVE;
        this.failedLoginAttempts = 0;
        this.createdAt = now;
        this.updatedAt = now;
        this.roles.addAll(roles);
    }

    public boolean isCurrentlyLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    public boolean isDisabled() {
        return status == UserStatus.DISABLED;
    }

    /**
     * Clears an expired lockout window before evaluating credentials.
     */
    public void unlockIfExpired(Instant now) {
        if (lockedUntil != null && !lockedUntil.isAfter(now)) {
            this.lockedUntil = null;
            this.failedLoginAttempts = 0;
            if (this.status == UserStatus.LOCKED) {
                this.status = UserStatus.ACTIVE;
            }
            this.updatedAt = now;
        }
    }

    /**
     * Records a failed login attempt and locks the account once maxAttempts is reached.
     *
     * @return true if this attempt triggered an account lock
     */
    public boolean recordFailedLogin(Instant now, int maxAttempts, Duration lockDuration) {
        this.failedLoginAttempts++;
        this.updatedAt = now;
        if (this.failedLoginAttempts >= maxAttempts) {
            this.status = UserStatus.LOCKED;
            this.lockedUntil = now.plus(lockDuration);
            return true;
        }
        return false;
    }

    public void resetFailedLogins(Instant now) {
        this.failedLoginAttempts = 0;
        this.lockedUntil = null;
        if (this.status == UserStatus.LOCKED) {
            this.status = UserStatus.ACTIVE;
        }
        this.updatedAt = now;
    }

    public void updateRoles(Set<Role> assignedRoles, Instant now) {
        this.roles.clear();
        this.roles.addAll(assignedRoles);
        this.updatedAt = now;
    }

    public void applyAdminStatusChange(UserStatus targetStatus, Instant now) {
        this.status = targetStatus;
        if (targetStatus == UserStatus.ACTIVE) {
            this.failedLoginAttempts = 0;
            this.lockedUntil = null;
        }
        this.updatedAt = now;
    }
}
