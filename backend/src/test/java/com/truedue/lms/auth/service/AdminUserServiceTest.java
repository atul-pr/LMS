package com.truedue.lms.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.truedue.lms.audit.service.AuditService;
import com.truedue.lms.auth.dto.AdminUserResponse;
import com.truedue.lms.auth.entity.Role;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.entity.User;
import com.truedue.lms.auth.entity.UserStatus;
import com.truedue.lms.auth.exception.ResourceNotFoundException;
import com.truedue.lms.auth.repository.RoleRepository;
import com.truedue.lms.auth.repository.UserRepository;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.common.exception.BadRequestException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AdminUserServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-01T10:15:30Z");

    @Mock
    private UserRepository userRepository;

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private AuditService auditService;

    private AdminUserService adminUserService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        adminUserService = new AdminUserService(userRepository, roleRepository, auditService, fixedClock);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listUsersReturnsMappedPageWithSortedRoles() {
        User alice = buildUser(10L, "alice@truedue.com", "Alice Rao", UserStatus.ACTIVE, Set.of(RoleName.LOAN_OFFICER, RoleName.APPROVER));
        when(userRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(alice), PageRequest.of(0, 20), 1));

        PagedResponse<AdminUserResponse> result = adminUserService.listUsers("alice", RoleName.APPROVER, PageRequest.of(0, 20));

        assertThat(result.totalElements()).isEqualTo(1);
        assertThat(result.content()).hasSize(1);
        AdminUserResponse row = result.content().get(0);
        assertThat(row.id()).isEqualTo(10L);
        assertThat(row.roles()).containsExactly("APPROVER", "LOAN_OFFICER");

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(userRepository).findAll(any(Specification.class), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getSort().getOrderFor("id")).isNotNull();
    }

    @Test
    void listUsersRejectsUnsupportedSortFieldAndOversizedPage() {
        assertThatThrownBy(() -> adminUserService.listUsers(null, null, PageRequest.of(0, 200)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Page size");

        assertThatThrownBy(() -> adminUserService.listUsers(null, null, PageRequest.of(0, 20, Sort.by("passwordHash"))))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Unsupported sort field");
    }

    @Test
    void updateUserRolesPersistsNewRolesAndAuditsChange() {
        User target = buildUser(42L, "officer@truedue.com", "Ravi Kumar", UserStatus.ACTIVE, Set.of(RoleName.CUSTOMER));
        Role officer = new Role(RoleName.LOAN_OFFICER, "Officer", FIXED_NOW);
        Role approver = new Role(RoleName.APPROVER, "Approver", FIXED_NOW);
        AuthPrincipal adminActor = new AuthPrincipal(1L, "admin@truedue.com", Set.of("ROLE_ADMIN"));

        when(userRepository.findWithRolesById(42L)).thenReturn(Optional.of(target));
        when(roleRepository.findByNameIn(Set.of(RoleName.LOAN_OFFICER, RoleName.APPROVER)))
                .thenReturn(List.of(officer, approver));
        when(userRepository.save(target)).thenReturn(target);

        AdminUserResponse updated = adminUserService.updateUserRoles(
                42L,
                Set.of(RoleName.LOAN_OFFICER, RoleName.APPROVER),
                adminActor
        );

        assertThat(updated.roles()).containsExactly("APPROVER", "LOAN_OFFICER");
        verify(auditService).record(
                eq("USER"),
                eq(42L),
                eq("USER_ROLES_UPDATED"),
                eq(Map.of("roles", List.of("CUSTOMER"))),
                eq(Map.of("roles", List.of("APPROVER", "LOAN_OFFICER")))
        );
    }

    @Test
    void updateUserRolesPreventsSelfDemotionAndEmptyRoles() {
        AuthPrincipal adminActor = new AuthPrincipal(1L, "admin@truedue.com", Set.of("ROLE_ADMIN"));

        assertThatThrownBy(() -> adminUserService.updateUserRoles(1L, Set.of(RoleName.LOAN_OFFICER), adminActor))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("own ADMIN role");

        assertThatThrownBy(() -> adminUserService.updateUserRoles(42L, Set.of(), adminActor))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("At least one role");
    }

    @Test
    void updateUserStatusUnlocksLockedUserResetsAttemptsAndAudits() {
        User locked = buildUser(77L, "locked@truedue.com", "Locked User", UserStatus.LOCKED, Set.of(RoleName.CUSTOMER));
        ReflectionTestUtils.setField(locked, "failedLoginAttempts", 5);
        ReflectionTestUtils.setField(locked, "lockedUntil", FIXED_NOW.plusSeconds(900));
        AuthPrincipal adminActor = new AuthPrincipal(1L, "admin@truedue.com", Set.of("ROLE_ADMIN"));

        when(userRepository.findWithRolesById(77L)).thenReturn(Optional.of(locked));
        when(userRepository.save(locked)).thenReturn(locked);

        AdminUserResponse unlocked = adminUserService.updateUserStatus(77L, UserStatus.ACTIVE, adminActor);

        assertThat(unlocked.status()).isEqualTo("ACTIVE");
        assertThat(unlocked.failedLoginAttempts()).isZero();
        assertThat(unlocked.lockedUntil()).isNull();
        verify(auditService).record(
                eq("USER"),
                eq(77L),
                eq("USER_STATUS_UPDATED"),
                any(Map.class),
                any(Map.class)
        );
    }

    @Test
    void updateUserStatusPreventsSelfDisableAndHandlesMissingUser() {
        AuthPrincipal adminActor = new AuthPrincipal(1L, "admin@truedue.com", Set.of("ROLE_ADMIN"));

        assertThatThrownBy(() -> adminUserService.updateUserStatus(1L, UserStatus.DISABLED, adminActor))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("disable their own account");

        when(userRepository.findWithRolesById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> adminUserService.updateUserStatus(999L, UserStatus.DISABLED, adminActor))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private User buildUser(Long id, String email, String fullName, UserStatus status, Set<RoleName> roleNames) {
        Set<Role> roles = roleNames.stream()
                .map(name -> new Role(name, name.name(), FIXED_NOW))
                .collect(java.util.stream.Collectors.toSet());
        User user = new User(email, "hash", fullName, roles, FIXED_NOW);
        ReflectionTestUtils.setField(user, "id", id);
        ReflectionTestUtils.setField(user, "status", status);
        return user;
    }
}
