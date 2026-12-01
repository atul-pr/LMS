package com.truedue.lms.audit.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.truedue.lms.audit.dto.AuditLogResponse;
import com.truedue.lms.audit.service.AuditService;
import com.truedue.lms.auth.config.CorsProperties;
import com.truedue.lms.auth.config.JwtProperties;
import com.truedue.lms.auth.entity.Role;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.entity.User;
import com.truedue.lms.auth.security.JsonAccessDeniedHandler;
import com.truedue.lms.auth.security.JsonAuthenticationEntryPoint;
import com.truedue.lms.auth.security.JwtAuthenticationFilter;
import com.truedue.lms.auth.security.SecurityConfig;
import com.truedue.lms.auth.service.JwtService;
import com.truedue.lms.common.config.TimeConfig;
import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.common.exception.GlobalExceptionHandler;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = AdminAuditLogController.class)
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
class AdminAuditLogControllerMockMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private AuditService auditService;

    @Test
    void restrictsAuditLogEndpointToAdminAndSupportsFilters() throws Exception {
        String officerToken = issueToken(201L, "officer@truedue.test", RoleName.LOAN_OFFICER);
        String adminToken = issueToken(1L, "admin@truedue.test", RoleName.ADMIN);

        mockMvc.perform(get("/api/admin/audit-logs"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/audit-logs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + officerToken))
                .andExpect(status().isForbidden());

        Instant now = Instant.parse("2026-12-01T12:00:00Z");
        when(auditService.listAuditLogs(eq("USER"), eq("STAFF_USER_CREATED"), eq(1L), any()))
                .thenReturn(new PagedResponse<>(
                        List.of(new AuditLogResponse(91L, 1L, "USER", 55L, "STAFF_USER_CREATED", null, "Kavita", now)),
                        0, 20, 1, 1, true, true
                ));

        mockMvc.perform(get("/api/admin/audit-logs")
                        .param("entityType", "USER")
                        .param("action", "STAFF_USER_CREATED")
                        .param("actorUserId", "1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].action").value("STAFF_USER_CREATED"));
    }

    private String issueToken(Long userId, String email, RoleName roleName) {
        Instant now = Instant.now();
        Role role = new Role(roleName, roleName.name(), now);
        User user = new User(email, "hash", "Test User", Set.of(role), now);
        ReflectionTestUtils.setField(user, "id", userId);
        return jwtService.generateAccessToken(user).token();
    }
}
