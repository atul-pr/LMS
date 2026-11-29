package com.rinkosh.lms.auth.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rinkosh.lms.auth.config.CorsProperties;
import com.rinkosh.lms.auth.config.JwtProperties;
import com.rinkosh.lms.auth.dto.UserProfileResponse;
import com.rinkosh.lms.auth.entity.Role;
import com.rinkosh.lms.auth.entity.RoleName;
import com.rinkosh.lms.auth.entity.User;
import com.rinkosh.lms.auth.security.JsonAccessDeniedHandler;
import com.rinkosh.lms.auth.security.JsonAuthenticationEntryPoint;
import com.rinkosh.lms.auth.security.JwtAuthenticationFilter;
import com.rinkosh.lms.auth.security.SecurityConfig;
import com.rinkosh.lms.auth.service.AuthService;
import com.rinkosh.lms.auth.service.JwtService;
import com.rinkosh.lms.common.config.TimeConfig;
import com.rinkosh.lms.common.exception.GlobalExceptionHandler;
import java.time.Instant;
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

@WebMvcTest(controllers = AuthController.class)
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
        "rinkosh.security.jwt.secret=test-only-signing-secret-must-exceed-32-bytes",
        "rinkosh.security.jwt.issuer=rinkosh-lms",
        "rinkosh.security.jwt.access-token-expiration=PT15M",
        "rinkosh.security.jwt.refresh-token-expiration=P7D",
        "rinkosh.cors.allowed-origins=http://localhost:4200"
})
class AuthControllerSecurityMockMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private AuthService authService;

    @Test
    void customerReceives403OnAdminOnlyEndpoint() throws Exception {
        String customerToken = issueToken(101L, "customer@rinkosh.test", RoleName.CUSTOMER);

        mockMvc.perform(get("/api/auth/admin/ping")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void adminCanAccessAdminOnlyEndpoint() throws Exception {
        String adminToken = issueToken(1L, "admin@rinkosh.test", RoleName.ADMIN);

        mockMvc.perform(get("/api/auth/admin/ping")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"))
                .andExpect(jsonPath("$.actor").value("admin@rinkosh.test"));
    }

    @Test
    void unauthenticatedRequestToMeReturns401Json() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void authenticatedUserCanFetchMe() throws Exception {
        String customerToken = issueToken(101L, "customer@rinkosh.test", RoleName.CUSTOMER);
        when(authService.getCurrentUser(101L)).thenReturn(new UserProfileResponse(
                101L,
                "customer@rinkosh.test",
                "Demo Customer",
                "ACTIVE",
                Set.of("CUSTOMER"),
                Instant.parse("2026-11-29T12:00:00Z")
        ));

        mockMvc.perform(get("/api/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("customer@rinkosh.test"))
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER"));
    }

    @Test
    void invalidLoginPayloadReturnsValidationError() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.fieldErrors.password").exists());
    }

    private String issueToken(Long userId, String email, RoleName roleName) {
        Instant now = Instant.now();
        Role role = new Role(roleName, roleName.name(), now);
        User user = new User(email, "hashed", "Demo User", Set.of(role), now);
        ReflectionTestUtils.setField(user, "id", userId);
        return jwtService.generateAccessToken(user).token();
    }
}
