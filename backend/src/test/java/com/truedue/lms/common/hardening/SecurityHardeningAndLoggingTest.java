package com.truedue.lms.common.hardening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.truedue.lms.auth.config.CorsProperties;
import com.truedue.lms.auth.config.JwtProperties;
import com.truedue.lms.auth.controller.AuthController;
import com.truedue.lms.auth.entity.Role;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.entity.User;
import com.truedue.lms.auth.security.JsonAccessDeniedHandler;
import com.truedue.lms.auth.security.JsonAuthenticationEntryPoint;
import com.truedue.lms.auth.security.JwtAuthenticationFilter;
import com.truedue.lms.auth.security.SecurityConfig;
import com.truedue.lms.auth.service.AuthService;
import com.truedue.lms.auth.service.JwtService;
import com.truedue.lms.common.config.TimeConfig;
import com.truedue.lms.common.exception.GlobalExceptionHandler;
import com.truedue.lms.common.health.DatabaseHealthIndicator;
import com.truedue.lms.common.logging.CorrelationIdFilter;
import com.truedue.lms.common.logging.LogMasker;
import com.truedue.lms.common.web.HealthController;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Set;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.Status;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class SecurityHardeningAndLoggingTest {

    @Test
    void logMaskerRedactsEmailsTokensAndIdNumbersAndStripsCrlf() {
        String raw = "Login for aarav.sharma@truedue.test with Bearer abc.def.ghi "
                + "token eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.sig123 "
                + "refreshToken=opaque-refresh-999 nationalId=123456789012 "
                + "pan=ABCDE1234F card=1234-5678-9012\r\nFORGED_LINE";

        String masked = LogMasker.mask(raw);

        assertThat(masked).contains("a***@truedue.test");
        assertThat(masked).doesNotContain("aarav.sharma@truedue.test");
        assertThat(masked).contains("Bearer [REDACTED]");
        assertThat(masked).doesNotContain("abc.def.ghi");
        assertThat(masked).contains("[REDACTED_JWT]");
        assertThat(masked).doesNotContain("eyJhbGciOiJIUzI1NiJ9");
        assertThat(masked).contains("refreshToken=[REDACTED]");
        assertThat(masked).doesNotContain("opaque-refresh-999");
        assertThat(masked).contains("nationalId=****-9012");
        assertThat(masked).contains("*****XXXX");
        assertThat(masked).contains("****-****-9012");
        assertThat(masked).doesNotContain("\n").doesNotContain("\r");
    }

    @Test
    void databaseHealthIndicatorReportsUpForLiveDatabaseAndDownOnFailure() throws Exception {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl("jdbc:h2:mem:health_check_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        config.setDriverClassName("org.h2.Driver");
        config.setUsername("sa");
        config.setPassword("");

        try (HikariDataSource ds = new HikariDataSource(config)) {
            DatabaseHealthIndicator indicator = new DatabaseHealthIndicator(ds);
            var health = indicator.health();
            assertThat(health.getStatus()).isEqualTo(Status.UP);
            assertThat(health.getDetails()).containsEntry("database", "H2");
            assertThat(health.getDetails()).containsEntry("validationQuery", "SELECT 1");
        }

        DataSource brokenDs = mock(DataSource.class);
        when(brokenDs.getConnection()).thenThrow(new SQLException("Connection refused"));
        DatabaseHealthIndicator brokenIndicator = new DatabaseHealthIndicator(brokenDs);
        assertThat(brokenIndicator.health().getStatus()).isEqualTo(Status.DOWN);
    }

    @WebMvcTest(controllers = {HealthController.class, AuthController.class, StubActuatorController.class})
    @Import({
            SecurityConfig.class,
            JwtAuthenticationFilter.class,
            JsonAuthenticationEntryPoint.class,
            JsonAccessDeniedHandler.class,
            GlobalExceptionHandler.class,
            JwtService.class,
            TimeConfig.class,
            CorrelationIdFilter.class,
            StubActuatorController.class
    })
    @EnableConfigurationProperties({JwtProperties.class, CorsProperties.class})
    @TestPropertySource(properties = {
            "truedue.security.jwt.secret=test-only-signing-secret-must-exceed-32-bytes",
            "truedue.security.jwt.issuer=truedue-lms",
            "truedue.security.jwt.access-token-expiration=PT15M",
            "truedue.security.jwt.refresh-token-expiration=P7D",
            "truedue.cors.allowed-origins=http://localhost:4200"
    })
    static class HardeningWebMvcTest {

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private JwtService jwtService;

        @MockitoBean
        private AuthService authService;

        @Test
        void emitsSecurityHeadersEchoesSafeCorrelationIdAndEnforcesAdminOnActuator() throws Exception {
            mockMvc.perform(get("/api/health")
                            .header(CorrelationIdFilter.HEADER_NAME, "req-trace-123"))
                    .andExpect(status().isOk())
                    .andExpect(header().string(CorrelationIdFilter.HEADER_NAME, "req-trace-123"))
                    .andExpect(header().string("X-Frame-Options", "DENY"))
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                    .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                    .andExpect(header().string("Content-Security-Policy",
                            "default-src 'self'; frame-ancestors 'none'; object-src 'none'"))
                    .andExpect(header().exists("Permissions-Policy"));

            // Malformed correlation IDs are replaced cleanly with a fresh UUID
            mockMvc.perform(get("/api/health")
                            .header(CorrelationIdFilter.HEADER_NAME, "bad header value!"))
                    .andExpect(status().isOk())
                    .andExpect(header().string(CorrelationIdFilter.HEADER_NAME,
                            org.hamcrest.Matchers.matchesPattern("^[0-9a-fA-F-]{36}$")));
            assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();

            // Actuator health is public; metrics & info require ADMIN role
            mockMvc.perform(get("/actuator/health"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"));

            String customerToken = issueToken(101L, "customer@truedue.test", RoleName.CUSTOMER);
            String adminToken = issueToken(1L, "admin@truedue.test", RoleName.ADMIN);

            mockMvc.perform(get("/actuator/metrics"))
                    .andExpect(status().isUnauthorized());

            mockMvc.perform(get("/actuator/metrics")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get("/actuator/metrics")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                    .andExpect(status().isOk());
        }

        private String issueToken(Long userId, String email, RoleName roleName) {
            Instant now = Instant.now();
            Role role = new Role(roleName, roleName.name(), now);
            User user = new User(email, "hashed", "Demo User", Set.of(role), now);
            ReflectionTestUtils.setField(user, "id", userId);
            return jwtService.generateAccessToken(user).token();
        }
    }

    @RestController
    static class StubActuatorController {

        @GetMapping("/actuator/health")
        public java.util.Map<String, String> health() {
            return java.util.Map.of("status", "UP");
        }

        @GetMapping("/actuator/metrics")
        public java.util.Map<String, String> metrics() {
            return java.util.Map.of("status", "OK");
        }
    }
}
