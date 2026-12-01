package com.truedue.lms.auth.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.truedue.lms.auth.config.CorsProperties;
import com.truedue.lms.auth.config.JwtProperties;
import com.truedue.lms.auth.dto.AdminUserDirectoryResponse;
import com.truedue.lms.auth.dto.AdminUserResponse;
import com.truedue.lms.auth.dto.AdminUserScope;
import com.truedue.lms.auth.entity.Role;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.entity.User;
import com.truedue.lms.auth.entity.UserStatus;
import com.truedue.lms.auth.security.JsonAccessDeniedHandler;
import com.truedue.lms.auth.security.JsonAuthenticationEntryPoint;
import com.truedue.lms.auth.security.JwtAuthenticationFilter;
import com.truedue.lms.auth.security.SecurityConfig;
import com.truedue.lms.auth.service.AdminUserService;
import com.truedue.lms.auth.service.JwtService;
import com.truedue.lms.common.config.TimeConfig;
import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.common.exception.ConflictException;
import com.truedue.lms.common.exception.GlobalExceptionHandler;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = AdminUserController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        JsonAuthenticationEntryPoint.class,
        JsonAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        JwtService.class,
        TimeConfig.class
})
@EnableConfigurationProperties({JwtProperties.class, CorsProperties.class})
@TestPropertySource(properties = {
        "truedue.security.jwt.secret=test-only-signing-secret-must-exceed-32-bytes",
        "truedue.security.jwt.issuer=truedue-lms",
        "truedue.security.jwt.access-token-expiration=PT15M",
        "truedue.security.jwt.refresh-token-expiration=P7D",
        "truedue.cors.allowed-origins=http://localhost:4200"
})
class AdminUserControllerMockMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private AdminUserService adminUserService;

    @Test
    void requiresAdminRoleAndRejectsUnauthorizedOrForbiddenUsers() throws Exception {
        String customerToken = issueToken(101L, "customer@truedue.test", RoleName.CUSTOMER);
        String officerToken = issueToken(102L, "officer@truedue.test", RoleName.LOAN_OFFICER);

        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Staff\",\"email\":\"s@truedue.test\",\"temporaryPassword\":\"TempPass!123\",\"roles\":[\"LOAN_OFFICER\"]}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/admin/users/10/roles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[\"ADMIN\"]}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/admin/users/10/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanListUsersWithScopeCreateStaffUpdateRolesAndToggleStatus() throws Exception {
        String adminToken = issueToken(1L, "admin@truedue.test", RoleName.ADMIN);
        Instant now = Instant.parse("2026-12-01T09:00:00Z");

        AdminUserResponse sampleUser = new AdminUserResponse(
                10L,
                "Aarav Sharma",
                "aarav@truedue.test",
                "ACTIVE",
                new LinkedHashSet<>(List.of("CUSTOMER", "LOAN_OFFICER")),
                0,
                null,
                now
        );

        when(adminUserService.listUsers(eq("aarav"), eq(RoleName.LOAN_OFFICER), eq(AdminUserScope.STAFF), any()))
                .thenReturn(new AdminUserDirectoryResponse(
                        List.of(sampleUser), 0, 20, 4, 1, true, true, 3, 0, 1
                ));
        when(adminUserService.createStaffUser(any(), any()))
                .thenReturn(new AdminUserResponse(
                        55L,
                        "Kavita Deshmukh",
                        "kavita@truedue.test",
                        "ACTIVE",
                        new LinkedHashSet<>(List.of("APPROVER")),
                        0,
                        null,
                        now
                ));
        when(adminUserService.updateUserRoles(eq(10L), eq(Set.of(RoleName.LOAN_OFFICER, RoleName.APPROVER)), any()))
                .thenReturn(new AdminUserResponse(
                        10L,
                        "Aarav Sharma",
                        "aarav@truedue.test",
                        "ACTIVE",
                        new LinkedHashSet<>(List.of("APPROVER", "LOAN_OFFICER")),
                        0,
                        null,
                        now
                ));
        when(adminUserService.updateUserStatus(eq(10L), eq(UserStatus.DISABLED), any()))
                .thenReturn(new AdminUserResponse(
                        10L,
                        "Aarav Sharma",
                        "aarav@truedue.test",
                        "DISABLED",
                        new LinkedHashSet<>(List.of("APPROVER", "LOAN_OFFICER")),
                        0,
                        null,
                        now
                ));
        when(adminUserService.updateUserStatus(eq(77L), eq(UserStatus.DISABLED), any()))
                .thenThrow(new ConflictException("ACTIVE_LOANS_EXIST", "Cannot disable user with active loans"));
        when(adminUserService.updateUserRoles(eq(1L), eq(Set.of(RoleName.LOAN_OFFICER)), any()))
                .thenThrow(new BadRequestException("SELF_DEMOTION_NOT_ALLOWED", "Administrators cannot remove their own ADMIN role"));

        mockMvc.perform(get("/api/admin/users")
                        .param("q", "aarav")
                        .param("role", "LOAN_OFFICER")
                        .param("scope", "STAFF")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.activeCount").value(3))
                .andExpect(jsonPath("$.disabledCount").value(1))
                .andExpect(jsonPath("$.content[0].email").value("aarav@truedue.test"))
                .andExpect(jsonPath("$.content[0].roles[0]").value("CUSTOMER"));

        mockMvc.perform(post("/api/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Kavita Deshmukh\",\"email\":\"kavita@truedue.test\",\"temporaryPassword\":\"TempPass!123\",\"roles\":[\"APPROVER\"]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(55))
                .andExpect(jsonPath("$.roles[0]").value("APPROVER"));

        mockMvc.perform(post("/api/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"\",\"email\":\"bad\",\"temporaryPassword\":\"short\",\"roles\":[]}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/admin/users/10/roles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[]}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/admin/users/10/roles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[\"LOAN_OFFICER\",\"APPROVER\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("APPROVER"))
                .andExpect(jsonPath("$.roles[1]").value("LOAN_OFFICER"));

        mockMvc.perform(patch("/api/admin/users/10/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISABLED"));

        mockMvc.perform(patch("/api/admin/users/77/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACTIVE_LOANS_EXIST"));

        mockMvc.perform(put("/api/admin/users/1/roles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[\"LOAN_OFFICER\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SELF_DEMOTION_NOT_ALLOWED"));
    }

    private String issueToken(Long userId, String email, RoleName roleName) {
        Instant now = Instant.now();
        Role role = new Role(roleName, roleName.name(), now);
        User user = new User(email, "hash", "Test User", Set.of(role), now);
        ReflectionTestUtils.setField(user, "id", userId);
        return jwtService.generateAccessToken(user).token();
    }
}
