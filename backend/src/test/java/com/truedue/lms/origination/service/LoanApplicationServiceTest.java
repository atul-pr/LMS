package com.truedue.lms.origination.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.truedue.lms.audit.dto.AuditLogResponse;
import com.truedue.lms.audit.service.AuditService;
import com.truedue.lms.common.outbox.OutboxService;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.common.exception.ConflictException;
import com.truedue.lms.common.exception.ForbiddenException;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.customer.service.CustomerQueryService.CustomerSummary;
import com.truedue.lms.integration.CreditScoreService;
import com.truedue.lms.integration.CreditScoreService.CreditScoreResult;
import com.truedue.lms.integration.KycService;
import com.truedue.lms.integration.KycService.KycResult;
import com.truedue.lms.origination.dto.CreateLoanApplicationDraftRequest;
import com.truedue.lms.origination.dto.LoanApplicationResponse;
import com.truedue.lms.origination.dto.UpdateLoanApplicationDraftRequest;
import com.truedue.lms.origination.entity.LoanApplication;
import com.truedue.lms.origination.entity.LoanProduct;
import com.truedue.lms.origination.entity.LoanProductStatus;
import com.truedue.lms.origination.repository.LoanApplicationRepository;
import com.truedue.lms.origination.repository.LoanProductRepository;
import com.truedue.lms.origination.statemachine.LoanStateMachine;
import com.truedue.lms.origination.statemachine.LoanStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class LoanApplicationServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-11-29T12:00:00Z");

    @Mock
    private LoanApplicationRepository loanApplicationRepository;

    @Mock
    private LoanProductRepository loanProductRepository;

    @Mock
    private CustomerQueryService customerQueryService;

    @Mock
    private LoanStateMachine loanStateMachine;

    @Mock
    private KycService kycService;

    @Mock
    private CreditScoreService creditScoreService;

    @Mock
    private AuditService auditService;

    @Mock
    private OutboxService outboxService;

    private LoanApplicationService service;

    @BeforeEach
    void setUp() {
        service = new LoanApplicationService(
                loanApplicationRepository,
                loanProductRepository,
                customerQueryService,
                loanStateMachine,
                kycService,
                creditScoreService,
                auditService,
                outboxService,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );
    }

    @Test
    void createDraftSucceedsWithinProductLimits() {
        AuthPrincipal customerPrincipal = new AuthPrincipal(101L, "customer@truedue.test", Set.of("CUSTOMER"));
        CustomerSummary customer = customerSummary(11L, 101L, "Aarav Mehta");
        LoanProduct product = activeProduct(1L);

        when(customerQueryService.findByUserId(101L)).thenReturn(Optional.of(customer));
        when(loanProductRepository.findByIdAndStatus(1L, LoanProductStatus.ACTIVE)).thenReturn(Optional.of(product));
        when(loanApplicationRepository.save(any(LoanApplication.class))).thenAnswer(invocation -> {
            LoanApplication saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 55L);
            ReflectionTestUtils.setField(saved, "version", 0L);
            return saved;
        });

        LoanApplicationResponse response = service.createDraft(
                customerPrincipal,
                new CreateLoanApplicationDraftRequest(1L, new BigDecimal("50000"), 12, " Home renovation ")
        );

        assertThat(response.id()).isEqualTo(55L);
        assertThat(response.status()).isEqualTo("DRAFT");
        assertThat(response.requestedAmount()).isEqualByComparingTo("50000.00");
        assertThat(response.purpose()).isEqualTo("Home renovation");
    }

    @Test
    void createDraftRejectsAmountOutsideProductLimits() {
        AuthPrincipal customerPrincipal = new AuthPrincipal(101L, "customer@truedue.test", Set.of("CUSTOMER"));
        CustomerSummary customer = customerSummary(11L, 101L, "Aarav Mehta");
        LoanProduct product = activeProduct(1L);

        when(customerQueryService.findByUserId(101L)).thenReturn(Optional.of(customer));
        when(loanProductRepository.findByIdAndStatus(1L, LoanProductStatus.ACTIVE)).thenReturn(Optional.of(product));

        assertThatThrownBy(() -> service.createDraft(
                customerPrincipal,
                new CreateLoanApplicationDraftRequest(1L, new BigDecimal("500.00"), 12, "Too small")
        )).isInstanceOf(BadRequestException.class);
    }

    @Test
    void createDraftRejectsTenureOutsideProductLimits() {
        AuthPrincipal customerPrincipal = new AuthPrincipal(101L, "customer@truedue.test", Set.of("CUSTOMER"));
        CustomerSummary customer = customerSummary(11L, 101L, "Aarav Mehta");
        LoanProduct product = activeProduct(1L);

        when(customerQueryService.findByUserId(101L)).thenReturn(Optional.of(customer));
        when(loanProductRepository.findByIdAndStatus(1L, LoanProductStatus.ACTIVE)).thenReturn(Optional.of(product));

        assertThatThrownBy(() -> service.createDraft(
                customerPrincipal,
                new CreateLoanApplicationDraftRequest(1L, new BigDecimal("50000.00"), 72, "Tenure too long")
        )).isInstanceOf(BadRequestException.class);
    }

    @Test
    void updateDraftThrowsOptimisticLockFailureOnVersionMismatch() {
        AuthPrincipal customerPrincipal = new AuthPrincipal(101L, "customer@truedue.test", Set.of("CUSTOMER"));
        CustomerSummary customer = customerSummary(11L, 101L, "Aarav Mehta");
        LoanApplication existing = draftApplication(55L, 11L, activeProduct(1L), 2L);

        when(loanApplicationRepository.findWithProductById(55L)).thenReturn(Optional.of(existing));
        when(customerQueryService.findByUserId(101L)).thenReturn(Optional.of(customer));

        UpdateLoanApplicationDraftRequest staleRequest = new UpdateLoanApplicationDraftRequest(
                1L, new BigDecimal("60000.00"), 12, "Updated purpose", 1L
        );

        assertThatThrownBy(() -> service.updateDraft(55L, customerPrincipal, staleRequest))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    @Test
    void updateDraftRejectsSubmittedApplication() {
        AuthPrincipal customerPrincipal = new AuthPrincipal(101L, "customer@truedue.test", Set.of("CUSTOMER"));
        CustomerSummary customer = customerSummary(11L, 101L, "Aarav Mehta");
        LoanApplication existing = draftApplication(55L, 11L, activeProduct(1L), 1L);
        existing.markSubmitted(FIXED_NOW);

        when(loanApplicationRepository.findWithProductById(55L)).thenReturn(Optional.of(existing));
        when(customerQueryService.findByUserId(101L)).thenReturn(Optional.of(customer));

        UpdateLoanApplicationDraftRequest request = new UpdateLoanApplicationDraftRequest(
                1L, new BigDecimal("60000.00"), 12, "Updated purpose", 1L
        );

        assertThatThrownBy(() -> service.updateDraft(55L, customerPrincipal, request))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void submitDelegatesToLoanStateMachineAndRecordsAudit() {
        AuthPrincipal customerPrincipal = new AuthPrincipal(101L, "customer@truedue.test", Set.of("CUSTOMER"));
        CustomerSummary customer = customerSummary(11L, 101L, "Aarav Mehta");
        LoanApplication existing = draftApplication(55L, 11L, activeProduct(1L), 0L);

        when(loanApplicationRepository.findWithProductById(55L)).thenReturn(Optional.of(existing));
        when(customerQueryService.findByUserId(101L)).thenReturn(Optional.of(customer));
        when(loanApplicationRepository.save(existing)).thenReturn(existing);

        LoanApplicationResponse response = service.submit(55L, customerPrincipal);

        verify(loanStateMachine).validateTransition(LoanStatus.DRAFT, LoanStatus.SUBMITTED, RoleName.CUSTOMER);
        verify(auditService).record("LOAN_APPLICATION", 55L, "SUBMIT", "DRAFT", "SUBMITTED");
        assertThat(response.status()).isEqualTo("SUBMITTED");
        assertThat(response.submittedAt()).isEqualTo(FIXED_NOW);
    }

    @Test
    void startReviewRunsKycAndCreditChecksAndRecordsAudit() {
        AuthPrincipal officer = new AuthPrincipal(201L, "officer@truedue.test", Set.of("LOAN_OFFICER"));
        CustomerSummary applicant = customerSummary(11L, 101L, "Aarav Mehta");
        LoanApplication existing = draftApplication(55L, 11L, activeProduct(1L), 1L);
        existing.markSubmitted(FIXED_NOW);

        when(loanApplicationRepository.findWithProductById(55L)).thenReturn(Optional.of(existing));
        when(customerQueryService.findById(11L)).thenReturn(Optional.of(applicant));
        when(kycService.verify(any())).thenReturn(new KycResult(true, "VERIFIED", "MOCK-KYC-1234", "Passed"));
        when(creditScoreService.evaluate(any())).thenReturn(new CreditScoreResult(762, "LOW", "MOCK-BUR-1234"));
        when(loanApplicationRepository.save(existing)).thenReturn(existing);

        LoanApplicationResponse response = service.startReview(55L, officer);

        verify(loanStateMachine).validateTransition(LoanStatus.SUBMITTED, LoanStatus.UNDER_REVIEW, RoleName.LOAN_OFFICER);
        verify(auditService).record("LOAN_APPLICATION", 55L, "START_REVIEW", "SUBMITTED", "UNDER_REVIEW");
        assertThat(response.status()).isEqualTo("UNDER_REVIEW");
        assertThat(response.reviewerId()).isEqualTo(201L);
        assertThat(response.kycResult()).isEqualTo("VERIFIED");
        assertThat(response.creditScore()).isEqualTo(762);
    }

    @Test
    void approveSucceedsForIndependentApproverAndRecordsAudit() {
        AuthPrincipal approver = new AuthPrincipal(301L, "approver@truedue.test", Set.of("APPROVER"));
        CustomerSummary applicant = customerSummary(11L, 101L, "Aarav Mehta");
        LoanApplication existing = underReviewApplication(55L, 11L, 201L);

        when(loanApplicationRepository.findWithProductById(55L)).thenReturn(Optional.of(existing));
        when(customerQueryService.findById(11L)).thenReturn(Optional.of(applicant));
        when(loanApplicationRepository.save(existing)).thenReturn(existing);

        LoanApplicationResponse response = service.approve(55L, approver);

        verify(loanStateMachine).validateTransition(LoanStatus.UNDER_REVIEW, LoanStatus.APPROVED, RoleName.APPROVER);
        verify(auditService).record("LOAN_APPLICATION", 55L, "APPROVE", "UNDER_REVIEW", "APPROVED");
        verify(outboxService).enqueue(eq("LOAN_APPROVED"), eq(55L), any());
        assertThat(response.status()).isEqualTo("APPROVED");
        assertThat(response.approverId()).isEqualTo(301L);
    }

    @Test
    void approveRejectsCreatorOrReviewerAsMakerCheckerViolation() {
        CustomerSummary applicant = customerSummary(11L, 101L, "Aarav Mehta");
        LoanApplication existing = underReviewApplication(55L, 11L, 201L);

        when(loanApplicationRepository.findWithProductById(55L)).thenReturn(Optional.of(existing));
        when(customerQueryService.findById(11L)).thenReturn(Optional.of(applicant));

        AuthPrincipal creatorWithApproverRole = new AuthPrincipal(101L, "creator@truedue.test", Set.of("APPROVER"));
        assertThatThrownBy(() -> service.approve(55L, creatorWithApproverRole))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("created the application");

        AuthPrincipal reviewerWithApproverRole = new AuthPrincipal(201L, "reviewer@truedue.test", Set.of("APPROVER"));
        assertThatThrownBy(() -> service.approve(55L, reviewerWithApproverRole))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("reviewed the application");
    }

    @Test
    void rejectSavesReasonApproverAndAudit() {
        AuthPrincipal approver = new AuthPrincipal(301L, "approver@truedue.test", Set.of("APPROVER"));
        CustomerSummary applicant = customerSummary(11L, 101L, "Aarav Mehta");
        LoanApplication existing = underReviewApplication(55L, 11L, 201L);

        when(loanApplicationRepository.findWithProductById(55L)).thenReturn(Optional.of(existing));
        when(customerQueryService.findById(11L)).thenReturn(Optional.of(applicant));
        when(loanApplicationRepository.save(existing)).thenReturn(existing);

        LoanApplicationResponse response = service.reject(55L, approver, " Insufficient income ");

        verify(loanStateMachine).validateTransition(LoanStatus.UNDER_REVIEW, LoanStatus.REJECTED, RoleName.APPROVER);
        verify(auditService).record("LOAN_APPLICATION", 55L, "REJECT", "UNDER_REVIEW", "REJECTED");
        assertThat(response.status()).isEqualTo("REJECTED");
        assertThat(response.approverId()).isEqualTo(301L);
        assertThat(response.rejectionReason()).isEqualTo("Insufficient income");
    }

    @Test
    void getByIdEnforcesCustomerOwnershipAndAllowsStaff() {
        LoanApplication existing = draftApplication(55L, 11L, activeProduct(1L), 0L);
        when(loanApplicationRepository.findWithProductById(55L)).thenReturn(Optional.of(existing));

        AuthPrincipal otherCustomer = new AuthPrincipal(102L, "other@truedue.test", Set.of("CUSTOMER"));
        when(customerQueryService.findByUserId(102L)).thenReturn(Optional.of(customerSummary(12L, 102L, "Other Customer")));
        assertThatThrownBy(() -> service.getById(55L, otherCustomer))
                .isInstanceOf(AccessDeniedException.class);

        AuthPrincipal officer = new AuthPrincipal(201L, "officer@truedue.test", Set.of("LOAN_OFFICER"));
        assertThat(service.getById(55L, officer).id()).isEqualTo(55L);
    }

    @Test
    void getHistoryEnforcesCustomerOwnershipAndReturnsAuditTimeline() {
        LoanApplication existing = draftApplication(55L, 11L, activeProduct(1L), 0L);
        when(loanApplicationRepository.findWithProductById(55L)).thenReturn(Optional.of(existing));

        AuthPrincipal otherCustomer = new AuthPrincipal(102L, "other@truedue.test", Set.of("CUSTOMER"));
        when(customerQueryService.findByUserId(102L)).thenReturn(Optional.of(customerSummary(12L, 102L, "Other Customer")));
        assertThatThrownBy(() -> service.getHistory(55L, otherCustomer))
                .isInstanceOf(AccessDeniedException.class);

        AuthPrincipal owner = new AuthPrincipal(101L, "customer@truedue.test", Set.of("CUSTOMER"));
        when(customerQueryService.findByUserId(101L)).thenReturn(Optional.of(customerSummary(11L, 101L, "Aarav Mehta")));
        AuditLogResponse entry = new AuditLogResponse(1L, 101L, "LOAN_APPLICATION", 55L, "SUBMIT", "DRAFT", "SUBMITTED", FIXED_NOW);
        when(auditService.getHistory("LOAN_APPLICATION", 55L)).thenReturn(List.of(entry));

        assertThat(service.getHistory(55L, owner)).containsExactly(entry);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listReturnsPagedResultsForStaffAndRejectsUnsupportedSort() {
        AuthPrincipal officer = new AuthPrincipal(201L, "officer@truedue.test", Set.of("LOAN_OFFICER"));
        LoanApplication app = draftApplication(55L, 11L, activeProduct(1L), 0L);
        Pageable validPage = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt"));
        when(loanApplicationRepository.findAll(any(Specification.class), eq(validPage)))
                .thenReturn(new PageImpl<>(List.of(app), validPage, 1));

        PagedResponse<LoanApplicationResponse> result = service.list(officer, LoanStatus.DRAFT, validPage);
        assertThat(result.content()).hasSize(1);
        assertThat(result.totalElements()).isEqualTo(1);

        Pageable badSortPage = PageRequest.of(0, 10, Sort.by("purpose"));
        assertThatThrownBy(() -> service.list(officer, null, badSortPage))
                .isInstanceOf(BadRequestException.class);
    }

    private CustomerSummary customerSummary(Long id, Long userId, String fullName) {
        return new CustomerSummary(
                id,
                userId,
                fullName,
                "customer@truedue.test",
                "XXXX-XXXX-4321",
                LocalDate.of(1994, 5, 14),
                "VERIFIED",
                new BigDecimal("80000.00")
        );
    }

    private LoanProduct activeProduct(Long id) {
        LoanProduct product = new LoanProduct(
                "PL-STD",
                "Personal Loan Standard",
                new BigDecimal("10000.00"),
                new BigDecimal("500000.00"),
                new BigDecimal("12.5000"),
                new BigDecimal("1.5000"),
                6,
                60,
                LoanProductStatus.ACTIVE,
                FIXED_NOW
        );
        ReflectionTestUtils.setField(product, "id", id);
        return product;
    }

    private LoanApplication draftApplication(Long id, Long customerId, LoanProduct product, Long version) {
        LoanApplication app = new LoanApplication(
                "APP-TEST00000001",
                customerId,
                product,
                new BigDecimal("50000.00"),
                12,
                "Home renovation",
                FIXED_NOW
        );
        ReflectionTestUtils.setField(app, "id", id);
        ReflectionTestUtils.setField(app, "version", version);
        return app;
    }

    private LoanApplication underReviewApplication(Long id, Long customerId, Long reviewerId) {
        LoanApplication app = draftApplication(id, customerId, activeProduct(1L), 2L);
        app.markSubmitted(FIXED_NOW);
        app.markUnderReview(reviewerId, "VERIFIED", 762, FIXED_NOW);
        return app;
    }

    @Test
    void customerCanCancelSubmittedApplicationAndRecordAuditLog() {
        LoanApplication app = draftApplication(55L, 11L, activeProduct(1L), 1L);
        app.markSubmitted(FIXED_NOW);
        AuthPrincipal owner = new AuthPrincipal(101L, "customer@truedue.test", Set.of("CUSTOMER"));

        when(loanApplicationRepository.findWithProductById(55L)).thenReturn(Optional.of(app));
        when(customerQueryService.findByUserId(101L))
                .thenReturn(Optional.of(customerSummary(11L, 101L, "Aarav Sharma")));
        when(loanApplicationRepository.save(app)).thenReturn(app);

        LoanApplicationResponse cancelled = service.cancel(55L, owner);

        verify(loanStateMachine).validateTransition(LoanStatus.SUBMITTED, LoanStatus.CANCELLED, RoleName.CUSTOMER);
        assertThat(cancelled.status()).isEqualTo("CANCELLED");
        verify(auditService).record("LOAN_APPLICATION", 55L, "CANCEL", "SUBMITTED", "CANCELLED");
    }

    @Test
    void cancelRejectsUnderReviewApplicationTransition() {
        LoanApplication underReview = underReviewApplication(55L, 11L, 201L);
        AuthPrincipal owner = new AuthPrincipal(101L, "customer@truedue.test", Set.of("CUSTOMER"));

        when(loanApplicationRepository.findWithProductById(55L)).thenReturn(Optional.of(underReview));
        when(customerQueryService.findByUserId(101L))
                .thenReturn(Optional.of(customerSummary(11L, 101L, "Aarav Sharma")));
        doThrow(new com.truedue.lms.origination.statemachine.InvalidTransitionException(
                LoanStatus.UNDER_REVIEW, LoanStatus.CANCELLED, RoleName.CUSTOMER))
                .when(loanStateMachine)
                .validateTransition(LoanStatus.UNDER_REVIEW, LoanStatus.CANCELLED, RoleName.CUSTOMER);

        assertThatThrownBy(() -> service.cancel(55L, owner))
                .isInstanceOf(com.truedue.lms.origination.statemachine.InvalidTransitionException.class);
    }
}
