package com.truedue.lms.origination.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import com.truedue.lms.common.exception.GlobalExceptionHandler;
import com.truedue.lms.common.outbox.OutboxAdminController;
import com.truedue.lms.common.outbox.OutboxAdminService;
import com.truedue.lms.common.outbox.OutboxEvent;
import com.truedue.lms.common.outbox.OutboxStatus;
import com.truedue.lms.origination.dto.LoanProductResponse;
import com.truedue.lms.origination.service.LoanProductService;
import java.math.BigDecimal;
import java.time.Instant;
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

@WebMvcTest(controllers = {LoanProductController.class, OutboxAdminController.class})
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
class AdminProductAndOutboxMockMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private LoanProductService loanProductService;

    @MockitoBean
    private OutboxAdminService outboxAdminService;

    @Test
    void nonAdminGets403AndAdminCanManageProductsAndOutbox() throws Exception {
        String customerToken = issueToken(101L, "customer@truedue.test", RoleName.CUSTOMER);
        String adminToken = issueToken(1L, "admin@truedue.test", RoleName.ADMIN);

        mockMvc.perform(get("/api/loan-products/all")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/outbox/failed")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        LoanProductResponse createdProduct = new LoanProductResponse(
                10L, "EDU-01", "Education Loan",
                new BigDecimal("10000.00"), new BigDecimal("250000.00"),
                new BigDecimal("10.5000"), new BigDecimal("1.0000"),
                6, 48, "ACTIVE"
        );
        when(loanProductService.listAllProducts()).thenReturn(List.of(createdProduct));
        when(loanProductService.createProduct(any())).thenReturn(createdProduct);

        mockMvc.perform(get("/api/loan-products/all")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("EDU-01"));

        mockMvc.perform(post("/api/loan-products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "EDU-01",
                                  "name": "Education Loan",
                                  "minAmount": 10000.00,
                                  "maxAmount": 250000.00,
                                  "interestRate": 10.5000,
                                  "processingFeeRate": 1.0000,
                                  "minTenureMonths": 6,
                                  "maxTenureMonths": 48
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("EDU-01"));

        Instant now = Instant.parse("2026-12-01T00:00:00Z");
        OutboxEvent failedEvent = new OutboxEvent(
                7L, "LOAN_APPROVED", "55", "{}", OutboxStatus.FAILED, 5, now, now
        );
        OutboxEvent retriedEvent = new OutboxEvent(
                7L, "LOAN_APPROVED", "55", "{}", OutboxStatus.PENDING, 0, now, null
        );
        when(outboxAdminService.listFailedEvents(50)).thenReturn(List.of(failedEvent));
        when(outboxAdminService.retryFailedEvent(eq(7L))).thenReturn(retriedEvent);

        mockMvc.perform(get("/api/admin/outbox/failed")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(7))
                .andExpect(jsonPath("$[0].status").value("FAILED"));

        mockMvc.perform(post("/api/admin/outbox/7/retry")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.retryCount").value(0));
    }

    private String issueToken(Long userId, String email, RoleName roleName) {
        Instant now = Instant.now();
        Role role = new Role(roleName, roleName.name(), now);
        User user = new User(email, "hashed", "Demo User", Set.of(role), now);
        ReflectionTestUtils.setField(user, "id", userId);
        return jwtService.generateAccessToken(user).token();
    }
}
