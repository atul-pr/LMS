package com.truedue.lms.origination.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.truedue.lms.audit.dto.AuditLogResponse;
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
import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.common.exception.ForbiddenException;
import com.truedue.lms.common.exception.GlobalExceptionHandler;
import com.truedue.lms.origination.dto.LoanApplicationResponse;
import com.truedue.lms.origination.entity.LoanApplication;
import com.truedue.lms.origination.service.LoanApplicationService;
import com.truedue.lms.origination.statemachine.InvalidTransitionException;
import com.truedue.lms.origination.statemachine.LoanStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = LoanApplicationController.class)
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
class LoanApplicationControllerMockMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private LoanApplicationService loanApplicationService;

    @Test
    void customerCanCreateDraft() throws Exception {
        String token = issueToken(101L, "customer@truedue.test", RoleName.CUSTOMER);
        when(loanApplicationService.createDraft(any(AuthPrincipal.class), any()))
                .thenReturn(sampleResponse(55L, "DRAFT", 0L));

        mockMvc.perform(post("/api/loan-applications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "productId": 1,
                                  "requestedAmount": 50000.00,
                                  "tenureMonths": 12,
                                  "purpose": "Home renovation"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(55))
                .andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    void staffCannotCreateDraft() throws Exception {
        String token = issueToken(201L, "officer@truedue.test", RoleName.LOAN_OFFICER);

        mockMvc.perform(post("/api/loan-applications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "productId": 1,
                                  "requestedAmount": 50000.00,
                                  "tenureMonths": 12,
                                  "purpose": "Home renovation"
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void optimisticLockFailureMapsToHttp409() throws Exception {
        String token = issueToken(101L, "customer@truedue.test", RoleName.CUSTOMER);
        when(loanApplicationService.updateDraft(eq(55L), any(AuthPrincipal.class), any()))
                .thenThrow(new ObjectOptimisticLockingFailureException(LoanApplication.class, 55L));

        mockMvc.perform(put("/api/loan-applications/55")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "productId": 1,
                                  "requestedAmount": 60000.00,
                                  "tenureMonths": 12,
                                  "purpose": "Updated purpose",
                                  "version": 0
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK_CONFLICT"))
                .andExpect(jsonPath("$.message").value("The record was modified by another request. Please reload and retry."));
    }

    @Test
    void invalidTransitionOnSubmitMapsToHttp409() throws Exception {
        String token = issueToken(101L, "customer@truedue.test", RoleName.CUSTOMER);
        when(loanApplicationService.submit(eq(55L), any(AuthPrincipal.class)))
                .thenThrow(new InvalidTransitionException(LoanStatus.APPROVED, LoanStatus.SUBMITTED, RoleName.CUSTOMER));

        mockMvc.perform(post("/api/loan-applications/55/submit")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_LOAN_TRANSITION"));
    }

    @Test
    void staffCanListApplicationsWithPaginationAndStatusFilter() throws Exception {
        String token = issueToken(201L, "officer@truedue.test", RoleName.LOAN_OFFICER);
        PagedResponse<LoanApplicationResponse> paged = PagedResponse.from(
                new PageImpl<>(List.of(sampleResponse(55L, "SUBMITTED", 1L)), PageRequest.of(0, 10), 1)
        );
        when(loanApplicationService.list(any(AuthPrincipal.class), eq(LoanStatus.SUBMITTED), any(Pageable.class)))
                .thenReturn(paged);

        mockMvc.perform(get("/api/loan-applications?status=SUBMITTED&page=0&size=10&sort=createdAt,desc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(55))
                .andExpect(jsonPath("$.content[0].status").value("SUBMITTED"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void loanOfficerCanStartReview() throws Exception {
        String officerToken = issueToken(201L, "officer@truedue.test", RoleName.LOAN_OFFICER);
        when(loanApplicationService.startReview(eq(55L), any(AuthPrincipal.class)))
                .thenReturn(sampleResponse(55L, "UNDER_REVIEW", 2L));

        mockMvc.perform(post("/api/loan-applications/55/start-review")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"))
                .andExpect(jsonPath("$.reviewerId").value(201))
                .andExpect(jsonPath("$.kycResult").value("VERIFIED"))
                .andExpect(jsonPath("$.creditScore").value(762));
    }

    @Test
    void approverReceives403WithClearMessageOnMakerCheckerViolationByReviewer() throws Exception {
        String approverToken = issueToken(201L, "approver@truedue.test", RoleName.APPROVER);
        when(loanApplicationService.approve(eq(55L), any(AuthPrincipal.class)))
                .thenThrow(new ForbiddenException(
                        "MAKER_CHECKER_VIOLATION",
                        "Approver cannot be the user who reviewed the application"
                ));

        mockMvc.perform(post("/api/loan-applications/55/approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + approverToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("MAKER_CHECKER_VIOLATION"))
                .andExpect(jsonPath("$.message").value("Approver cannot be the user who reviewed the application"));
    }

    @Test
    void approverReceives403WithClearMessageOnMakerCheckerViolationByCreator() throws Exception {
        String approverToken = issueToken(101L, "creator-approver@truedue.test", RoleName.APPROVER);
        when(loanApplicationService.approve(eq(55L), any(AuthPrincipal.class)))
                .thenThrow(new ForbiddenException(
                        "MAKER_CHECKER_VIOLATION",
                        "Approver cannot be the user who created the application"
                ));

        mockMvc.perform(post("/api/loan-applications/55/approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + approverToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("MAKER_CHECKER_VIOLATION"))
                .andExpect(jsonPath("$.message").value("Approver cannot be the user who created the application"));
    }

    @Test
    void rejectWithoutReasonReturns400() throws Exception {
        String approverToken = issueToken(301L, "approver@truedue.test", RoleName.APPROVER);

        mockMvc.perform(post("/api/loan-applications/55/reject")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + approverToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.reason").exists());
    }

    @Test
    void wrongRoleGets403OnStartReviewAndApprove() throws Exception {
        String customerToken = issueToken(101L, "customer@truedue.test", RoleName.CUSTOMER);
        String officerToken = issueToken(201L, "officer@truedue.test", RoleName.LOAN_OFFICER);

        mockMvc.perform(post("/api/loan-applications/55/start-review")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(post("/api/loan-applications/55/approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + officerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void wrongStatusGets409OnStartReview() throws Exception {
        String officerToken = issueToken(201L, "officer@truedue.test", RoleName.LOAN_OFFICER);
        when(loanApplicationService.startReview(eq(55L), any(AuthPrincipal.class)))
                .thenThrow(new InvalidTransitionException(
                        LoanStatus.DRAFT, LoanStatus.UNDER_REVIEW, RoleName.LOAN_OFFICER));

        mockMvc.perform(post("/api/loan-applications/55/start-review")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + officerToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("INVALID_LOAN_TRANSITION"));
    }

    @Test
    void customerCanReadOwnHistoryOldestFirstViaApplicationsEndpoint() throws Exception {
        String customerToken = issueToken(101L, "customer@truedue.test", RoleName.CUSTOMER);
        Instant t1 = Instant.parse("2026-11-29T12:00:00Z");
        Instant t2 = Instant.parse("2026-11-29T12:05:00Z");
        when(loanApplicationService.getHistory(eq(55L), any(AuthPrincipal.class))).thenReturn(List.of(
                new AuditLogResponse(1L, 101L, "LOAN_APPLICATION", 55L, "SUBMIT", "DRAFT", "SUBMITTED", t1),
                new AuditLogResponse(2L, 201L, "LOAN_APPLICATION", 55L, "START_REVIEW", "SUBMITTED", "UNDER_REVIEW", t2)
        ));

        mockMvc.perform(get("/api/applications/55/history")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].action").value("SUBMIT"))
                .andExpect(jsonPath("$[1].action").value("START_REVIEW"));
    }

    @Test
    void customerCannotReadAnotherCustomersHistory() throws Exception {
        String otherCustomerToken = issueToken(102L, "other@truedue.test", RoleName.CUSTOMER);
        when(loanApplicationService.getHistory(eq(55L), any(AuthPrincipal.class)))
                .thenThrow(new AccessDeniedException("You do not have access to this loan application"));

        mockMvc.perform(get("/api/applications/55/history")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + otherCustomerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void customerCanCancelOwnApplicationWhileOfficerIsForbidden() throws Exception {
        String customerToken = issueToken(101L, "customer@truedue.test", RoleName.CUSTOMER);
        String officerToken = issueToken(201L, "officer@truedue.test", RoleName.LOAN_OFFICER);

        mockMvc.perform(post("/api/loan-applications/55/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + officerToken))
                .andExpect(status().isForbidden());

        when(loanApplicationService.cancel(eq(55L), any(AuthPrincipal.class)))
                .thenReturn(sampleResponse(55L, "CANCELLED", 2L));

        mockMvc.perform(post("/api/loan-applications/55/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    private LoanApplicationResponse sampleResponse(Long id, String status, Long version) {
        Instant now = Instant.parse("2026-11-29T12:00:00Z");
        return new LoanApplicationResponse(
                id,
                "APP-TEST00000001",
                11L,
                1L,
                "PL-STD",
                "Personal Loan Standard",
                new BigDecimal("50000.00"),
                12,
                new BigDecimal("12.5000"),
                "Home renovation",
                status,
                "UNDER_REVIEW".equals(status) ? 201L : null,
                "UNDER_REVIEW".equals(status) ? 201L : null,
                null,
                "UNDER_REVIEW".equals(status) ? "VERIFIED" : null,
                "UNDER_REVIEW".equals(status) ? 762 : null,
                null,
                "SUBMITTED".equals(status) ? now : null,
                null,
                version,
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
