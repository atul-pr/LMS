package com.truedue.lms.common.ratelimit;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.truedue.lms.auth.config.CorsProperties;
import com.truedue.lms.auth.config.JwtProperties;
import com.truedue.lms.auth.controller.AuthController;
import com.truedue.lms.auth.dto.AuthResponse;
import com.truedue.lms.auth.dto.LoginRequest;
import com.truedue.lms.auth.dto.UserProfileResponse;
import com.truedue.lms.auth.entity.Role;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.entity.User;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.auth.security.JsonAccessDeniedHandler;
import com.truedue.lms.auth.security.JsonAuthenticationEntryPoint;
import com.truedue.lms.auth.security.JwtAuthenticationFilter;
import com.truedue.lms.auth.security.SecurityConfig;
import com.truedue.lms.auth.service.AuthService;
import com.truedue.lms.auth.service.JwtService;
import com.truedue.lms.common.config.TimeConfig;
import com.truedue.lms.common.exception.GlobalExceptionHandler;
import com.truedue.lms.loanaccount.controller.RepaymentController;
import com.truedue.lms.loanaccount.dto.CreateRepaymentRequest;
import com.truedue.lms.loanaccount.dto.RepaymentResponse;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.loanaccount.entity.PaymentMethod;
import com.truedue.lms.loanaccount.entity.RepaymentStatus;
import com.truedue.lms.loanaccount.service.RepaymentService;
import com.truedue.lms.loanaccount.service.RepaymentService.RepaymentResult;
import java.math.BigDecimal;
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

@WebMvcTest(controllers = {AuthController.class, RepaymentController.class})
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        JsonAuthenticationEntryPoint.class,
        JsonAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        JwtService.class,
        TimeConfig.class,
        InMemoryRateLimiterService.class,
        RateLimitingFilter.class
})
@EnableConfigurationProperties({JwtProperties.class, CorsProperties.class, RateLimitProperties.class})
@TestPropertySource(properties = {
        "truedue.security.jwt.secret=test-only-signing-secret-must-exceed-32-bytes",
        "truedue.security.jwt.issuer=truedue-lms",
        "truedue.security.jwt.access-token-expiration=PT15M",
        "truedue.security.jwt.refresh-token-expiration=P7D",
        "truedue.cors.allowed-origins=http://localhost:4200",
        "truedue.rate-limit.login-capacity=2",
        "truedue.rate-limit.login-refill-period=PT1M",
        "truedue.rate-limit.repayment-capacity=2",
        "truedue.rate-limit.repayment-refill-period=PT1M"
})
class RateLimitingFilterMockMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private RepaymentService repaymentService;

    @Test
    void loginEndpointReturns429WithRetryAfterWhenCapacityExceeded() throws Exception {
        AuthResponse tokens = AuthResponse.bearer(
                "access",
                Instant.now().plusSeconds(900),
                "refresh",
                Instant.now().plusSeconds(86400),
                new UserProfileResponse(1L, "user@truedue.test", "Demo User", "ACTIVE", Set.of("CUSTOMER"), Instant.now())
        );
        when(authService.login(any(LoginRequest.class))).thenReturn(tokens);

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .header("X-Forwarded-For", "198.51.100.10")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"user@truedue.test\",\"password\":\"Secret123!\"}"))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "198.51.100.10")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@truedue.test\",\"password\":\"Secret123!\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void repaymentEndpointReturns429WithRetryAfterWhenCapacityExceeded() throws Exception {
        String token = issueCustomerToken(501L, "customer@truedue.test");
        RepaymentResponse response = new RepaymentResponse(
                901L,
                77L,
                new BigDecimal("100.00"),
                new BigDecimal("80.00"),
                new BigDecimal("20.00"),
                "PAY-RL01",
                PaymentMethod.UPI,
                RepaymentStatus.COMPLETED,
                new BigDecimal("920.00"),
                new BigDecimal("100.00"),
                LoanAccountStatus.ACTIVE,
                Instant.now()
        );
        when(repaymentService.recordRepayment(
                eq(77L), any(String.class), any(CreateRepaymentRequest.class), any(AuthPrincipal.class)))
                .thenReturn(new RepaymentResult(201, response));

        for (int i = 1; i <= 2; i++) {
            mockMvc.perform(post("/api/loan-accounts/77/repayments")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .header("Idempotency-Key", "rl-key-" + i)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"amount\":100.00}"))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(post("/api/loan-accounts/77/repayments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", "rl-key-3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100.00}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER,
                        org.hamcrest.Matchers.matchesPattern("^[1-9]\\d*$")))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.status", greaterThanOrEqualTo(429)));
    }

    private String issueCustomerToken(Long userId, String email) {
        Instant now = Instant.now();
        Role role = new Role(RoleName.CUSTOMER, RoleName.CUSTOMER.name(), now);
        User user = new User(email, "hashed", "Demo Customer", Set.of(role), now);
        ReflectionTestUtils.setField(user, "id", userId);
        return jwtService.generateAccessToken(user).token();
    }
}
