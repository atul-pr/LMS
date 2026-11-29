package com.truedue.lms.loanaccount.controller;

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
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.auth.security.JsonAccessDeniedHandler;
import com.truedue.lms.auth.security.JsonAuthenticationEntryPoint;
import com.truedue.lms.auth.security.JwtAuthenticationFilter;
import com.truedue.lms.auth.security.SecurityConfig;
import com.truedue.lms.auth.service.JwtService;
import com.truedue.lms.common.config.TimeConfig;
import com.truedue.lms.common.dto.KeysetPageResponse;
import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.common.exception.ConflictException;
import com.truedue.lms.common.exception.GlobalExceptionHandler;
import com.truedue.lms.common.exception.UnprocessableEntityException;
import com.truedue.lms.loanaccount.dto.CreateRepaymentRequest;
import com.truedue.lms.loanaccount.dto.EmiScheduleItemResponse;
import com.truedue.lms.loanaccount.dto.LoanAccountResponse;
import com.truedue.lms.loanaccount.dto.RepaymentResponse;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.loanaccount.entity.PaymentMethod;
import com.truedue.lms.loanaccount.entity.RepaymentStatus;
import com.truedue.lms.loanaccount.service.DisbursementService;
import com.truedue.lms.loanaccount.service.LoanAccountService;
import com.truedue.lms.loanaccount.service.RepaymentService;
import com.truedue.lms.loanaccount.service.RepaymentService.RepaymentResult;
import com.truedue.lms.origination.statemachine.InvalidTransitionException;
import com.truedue.lms.origination.statemachine.LoanStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {DisbursementController.class, LoanAccountController.class, RepaymentController.class})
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
class LoanAccountControllerMockMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private DisbursementService disbursementService;

    @MockitoBean
    private LoanAccountService loanAccountService;

    @MockitoBean
    private RepaymentService repaymentService;

    @Test
    void approverOrAdminCanDisburseApprovedApplication() throws Exception {
        String approverToken = issueToken(301L, "approver@truedue.test", RoleName.APPROVER);
        when(disbursementService.disburse(eq(55L), any(AuthPrincipal.class))).thenReturn(sampleAccount());

        mockMvc.perform(post("/api/applications/55/disburse")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + approverToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(77))
                .andExpect(jsonPath("$.accountNumber").value("LN-TEST0001"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void customerAndOfficerReceive403OnDisburse() throws Exception {
        String customerToken = issueToken(101L, "customer@truedue.test", RoleName.CUSTOMER);
        String officerToken = issueToken(201L, "officer@truedue.test", RoleName.LOAN_OFFICER);

        mockMvc.perform(post("/api/applications/55/disburse")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(post("/api/applications/55/disburse")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + officerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void disburseNonApprovedApplicationReturns409() throws Exception {
        String adminToken = issueToken(1L, "admin@truedue.test", RoleName.ADMIN);
        when(disbursementService.disburse(eq(55L), any(AuthPrincipal.class)))
                .thenThrow(new InvalidTransitionException(
                        LoanStatus.SUBMITTED, LoanStatus.DISBURSED, RoleName.ADMIN));

        mockMvc.perform(post("/api/applications/55/disburse")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("INVALID_LOAN_TRANSITION"));
    }

    @Test
    void customerCanViewOwnAccountAndScheduleWhileNonOwnerReceives403() throws Exception {
        String ownerToken = issueToken(101L, "customer@truedue.test", RoleName.CUSTOMER);
        String otherToken = issueToken(102L, "other@truedue.test", RoleName.CUSTOMER);

        when(loanAccountService.getAccount(eq(77L), any(AuthPrincipal.class))).thenReturn(sampleAccount());
        when(loanAccountService.getSchedule(eq(77L), any(AuthPrincipal.class))).thenReturn(List.of(
                new EmiScheduleItemResponse(
                        1L, 1, LocalDate.of(2026, 12, 29),
                        new BigDecimal("49751.24"), new BigDecimal("1000.00"),
                        new BigDecimal("50751.24"), BigDecimal.ZERO, BigDecimal.ZERO, "PENDING", null
                )
        ));

        mockMvc.perform(get("/api/loan-accounts/77")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(77));

        mockMvc.perform(get("/api/loan-accounts/77/schedule")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].installmentNumber").value(1))
                .andExpect(jsonPath("$[0].totalDue").value(50751.24));

        when(loanAccountService.getAccount(eq(77L), any(AuthPrincipal.class)))
                .thenThrow(new AccessDeniedException("Customers can only view their own loan accounts"));
        mockMvc.perform(get("/api/loan-accounts/77")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + otherToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        when(loanAccountService.listAccounts(any(AuthPrincipal.class), eq(null), any()))
                .thenReturn(new PagedResponse<>(List.of(sampleAccount()), 0, 20, 1L, 1, true, true));
        mockMvc.perform(get("/api/loan-accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].accountNumber").value("LN-TEST0001"))
                .andExpect(jsonPath("$.totalElements").value(1));

        when(loanAccountService.listAccountsCursor(any(AuthPrincipal.class), eq(null), eq(null), eq(20)))
                .thenReturn(new KeysetPageResponse<>(List.of(sampleAccount()), "opaque-cursor", true, 1));
        mockMvc.perform(get("/api/loan-accounts/cursor")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].accountNumber").value("LN-TEST0001"))
                .andExpect(jsonPath("$.nextCursor").value("opaque-cursor"))
                .andExpect(jsonPath("$.hasNext").value(true));
    }

    @Test
    void postRepaymentHandlesSuccessMissingHeaderConflictAndRejections() throws Exception {
        String customerToken = issueToken(101L, "customer@truedue.test", RoleName.CUSTOMER);
        Instant now = Instant.parse("2026-11-29T12:00:00Z");

        RepaymentResponse response = new RepaymentResponse(
                901L,
                77L,
                new BigDecimal("500.00"),
                new BigDecimal("400.00"),
                new BigDecimal("100.00"),
                "PAY-TEST0001",
                PaymentMethod.UPI,
                RepaymentStatus.COMPLETED,
                new BigDecimal("99600.00"),
                new BigDecimal("1402.48"),
                LoanAccountStatus.ACTIVE,
                now
        );
        when(repaymentService.recordRepayment(
                eq(77L), eq("key-1"), any(CreateRepaymentRequest.class), any(AuthPrincipal.class)))
                .thenReturn(new RepaymentResult(201, response));

        mockMvc.perform(post("/api/loan-accounts/77/repayments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":500.00,\"paymentMethod\":\"UPI\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(901))
                .andExpect(jsonPath("$.principalComponent").value(400.00))
                .andExpect(jsonPath("$.interestComponent").value(100.00));

        mockMvc.perform(post("/api/loan-accounts/77/repayments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":500.00}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MISSING_HEADER"));

        when(repaymentService.recordRepayment(
                eq(77L), eq("key-1"), any(CreateRepaymentRequest.class), any(AuthPrincipal.class)))
                .thenThrow(new UnprocessableEntityException(
                        "IDEMPOTENCY_KEY_CONFLICT",
                        "Idempotency-Key was already used with a different request payload"));

        mockMvc.perform(post("/api/loan-accounts/77/repayments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":600.00}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_CONFLICT"));

        when(repaymentService.recordRepayment(
                eq(77L), eq("key-overpay"), any(CreateRepaymentRequest.class), any(AuthPrincipal.class)))
                .thenThrow(new BadRequestException("OVERPAYMENT_NOT_ALLOWED", "Exceeds outstanding balance"));

        mockMvc.perform(post("/api/loan-accounts/77/repayments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .header("Idempotency-Key", "key-overpay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":999999.00}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OVERPAYMENT_NOT_ALLOWED"));

        when(repaymentService.recordRepayment(
                eq(77L), eq("key-closed"), any(CreateRepaymentRequest.class), any(AuthPrincipal.class)))
                .thenThrow(new ConflictException("LOAN_ACCOUNT_CLOSED", "Account is CLOSED"));

        mockMvc.perform(post("/api/loan-accounts/77/repayments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .header("Idempotency-Key", "key-closed")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100.00}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOAN_ACCOUNT_CLOSED"));
    }

    private LoanAccountResponse sampleAccount() {
        Instant now = Instant.parse("2026-11-29T12:00:00Z");
        return new LoanAccountResponse(
                77L,
                "LN-TEST0001",
                55L,
                11L,
                1L,
                new BigDecimal("100000.00"),
                new BigDecimal("12.0000"),
                2,
                new BigDecimal("100000.00"),
                new BigDecimal("1502.48"),
                0,
                "ACTIVE",
                now,
                LocalDate.of(2026, 12, 29),
                null,
                0L,
                now,
                now
        );
    }

    private String issueToken(Long userId, String email, RoleName roleName) {
        Instant now = Instant.now();
        Role role = new Role(roleName, roleName.name(), now);
        User user = new User(email, "hashed", "Demo User", Set.of(role), now);
        ReflectionTestUtils.setField(user, "id", userId);
        return jwtService.generateAccessToken(user).token();
    }
}
