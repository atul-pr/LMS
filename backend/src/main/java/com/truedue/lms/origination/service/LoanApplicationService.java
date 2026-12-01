package com.truedue.lms.origination.service;

import com.truedue.lms.audit.dto.AuditLogResponse;
import com.truedue.lms.audit.service.AuditService;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.common.exception.ConflictException;
import com.truedue.lms.common.exception.ForbiddenException;
import com.truedue.lms.common.exception.NotFoundException;
import com.truedue.lms.common.outbox.NotificationOutboxEventHandler;
import com.truedue.lms.common.outbox.OutboxService;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.customer.service.CustomerQueryService.CustomerSummary;
import com.truedue.lms.integration.CreditScoreService;
import com.truedue.lms.integration.CreditScoreService.CreditApplicant;
import com.truedue.lms.integration.CreditScoreService.CreditScoreResult;
import com.truedue.lms.integration.KycService;
import com.truedue.lms.integration.KycService.KycApplicant;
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
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orchestrates loan application draft lifecycle, review checks, maker-checker decisions, and auditing.
 */
@Service
@RequiredArgsConstructor
public class LoanApplicationService {

    private static final String AUDIT_ENTITY_TYPE = "LOAN_APPLICATION";
    private static final Set<String> STAFF_ROLES = Set.of(
            RoleName.LOAN_OFFICER.name(),
            RoleName.APPROVER.name(),
            RoleName.ADMIN.name()
    );
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "createdAt",
            "updatedAt",
            "submittedAt",
            "requestedAmount",
            "status"
    );

    private final LoanApplicationRepository loanApplicationRepository;
    private final LoanProductRepository loanProductRepository;
    private final CustomerQueryService customerQueryService;
    private final LoanStateMachine loanStateMachine;
    private final KycService kycService;
    private final CreditScoreService creditScoreService;
    private final AuditService auditService;
    private final OutboxService outboxService;
    private final Clock clock;

    @Transactional
    public LoanApplicationResponse createDraft(AuthPrincipal principal, CreateLoanApplicationDraftRequest request) {
        CustomerSummary customer = requireCustomerForUser(principal.userId());
        LoanProduct product = requireActiveProduct(request.productId());
        BigDecimal normalizedAmount = request.requestedAmount().setScale(2, RoundingMode.HALF_EVEN);
        validateProductLimits(product, normalizedAmount, request.tenureMonths());

        Instant now = Instant.now(clock);
        String applicationNumber = generateApplicationNumber();
        LoanApplication application = new LoanApplication(
                applicationNumber,
                customer.id(),
                product,
                normalizedAmount,
                request.tenureMonths(),
                request.purpose().trim(),
                now
        );
        return toResponse(loanApplicationRepository.save(application));
    }

    @Transactional
    public LoanApplicationResponse updateDraft(
            Long id,
            AuthPrincipal principal,
            UpdateLoanApplicationDraftRequest request
    ) {
        LoanApplication application = requireApplication(id);
        CustomerSummary callerCustomer = requireCustomerForUser(principal.userId());
        verifyCustomerOwnership(application, callerCustomer);

        if (application.getStatus() != LoanStatus.DRAFT) {
            throw new ConflictException(
                    "INVALID_APPLICATION_STATE",
                    "Only DRAFT applications can be edited; current status is " + application.getStatus()
            );
        }
        if (request.version() != null && !request.version().equals(application.getVersion())) {
            throw new ObjectOptimisticLockingFailureException(LoanApplication.class, id);
        }

        LoanProduct product = requireActiveProduct(request.productId());
        BigDecimal normalizedAmount = request.requestedAmount().setScale(2, RoundingMode.HALF_EVEN);
        validateProductLimits(product, normalizedAmount, request.tenureMonths());

        application.updateDraft(
                product,
                normalizedAmount,
                request.tenureMonths(),
                request.purpose().trim(),
                Instant.now(clock)
        );
        return toResponse(loanApplicationRepository.save(application));
    }

    @Transactional
    public LoanApplicationResponse submit(Long id, AuthPrincipal principal) {
        LoanApplication application = requireApplication(id);
        CustomerSummary callerCustomer = requireCustomerForUser(principal.userId());
        verifyCustomerOwnership(application, callerCustomer);

        LoanStatus previousStatus = application.getStatus();
        enforceTransition(previousStatus, LoanStatus.SUBMITTED, principal);
        validateProductLimits(
                application.getProduct(),
                application.getRequestedAmount(),
                application.getTenureMonths()
        );

        application.markSubmitted(Instant.now(clock));
        LoanApplication saved = loanApplicationRepository.save(application);
        auditService.record(AUDIT_ENTITY_TYPE, saved.getId(), "SUBMIT", previousStatus.name(), saved.getStatus().name());
        return toResponse(saved);
    }

    @Transactional
    public LoanApplicationResponse startReview(Long id, AuthPrincipal principal) {
        LoanApplication application = requireApplication(id);
        LoanStatus previousStatus = application.getStatus();
        enforceTransition(previousStatus, LoanStatus.UNDER_REVIEW, principal);

        CustomerSummary applicant = customerQueryService.findById(application.getCustomerId())
                .orElseThrow(() -> new NotFoundException("Customer profile not found: " + application.getCustomerId()));

        KycResult kycResult = kycService.verify(new KycApplicant(
                applicant.fullName(),
                applicant.email(),
                applicant.nationalIdMasked(),
                applicant.dateOfBirth()
        ));
        CreditScoreResult creditResult = creditScoreService.evaluate(new CreditApplicant(
                applicant.fullName(),
                applicant.nationalIdMasked(),
                applicant.dateOfBirth(),
                applicant.monthlyIncome()
        ));

        application.markUnderReview(
                principal.userId(),
                kycResult.status(),
                creditResult.score(),
                Instant.now(clock)
        );
        LoanApplication saved = loanApplicationRepository.save(application);
        auditService.record(AUDIT_ENTITY_TYPE, saved.getId(), "START_REVIEW", previousStatus.name(), saved.getStatus().name());
        return toResponse(saved);
    }

    @Transactional
    public LoanApplicationResponse approve(Long id, AuthPrincipal principal) {
        LoanApplication application = requireApplication(id);
        LoanStatus previousStatus = application.getStatus();
        enforceTransition(previousStatus, LoanStatus.APPROVED, principal);
        verifyMakerChecker(application, principal);

        Instant decidedAt = Instant.now(clock);
        application.markApproved(principal.userId(), decidedAt);
        LoanApplication saved = loanApplicationRepository.save(application);
        auditService.record(AUDIT_ENTITY_TYPE, saved.getId(), "APPROVE", previousStatus.name(), saved.getStatus().name());
        java.util.Map<String, Object> approvedPayload = new java.util.LinkedHashMap<>();
        approvedPayload.put("applicationId", saved.getId());
        approvedPayload.put("applicationNumber", saved.getApplicationNumber());
        approvedPayload.put("customerId", saved.getCustomerId());
        approvedPayload.put("approvedByUserId", principal.userId());
        approvedPayload.put("requestedAmount", saved.getRequestedAmount());
        approvedPayload.put("decidedAt", decidedAt.toString());
        customerQueryService.findById(saved.getCustomerId()).ifPresent(customer -> {
            if (customer.email() != null && !customer.email().isBlank()) {
                approvedPayload.put("customerEmail", customer.email());
            }
            if (customer.fullName() != null && !customer.fullName().isBlank()) {
                approvedPayload.put("customerName", customer.fullName());
            }
        });
        outboxService.enqueue(
                NotificationOutboxEventHandler.EVENT_LOAN_APPROVED,
                saved.getId(),
                approvedPayload
        );
        return toResponse(saved);
    }

    @Transactional
    public LoanApplicationResponse reject(Long id, AuthPrincipal principal, String reason) {
        LoanApplication application = requireApplication(id);
        LoanStatus previousStatus = application.getStatus();
        enforceTransition(previousStatus, LoanStatus.REJECTED, principal);
        verifyMakerChecker(application, principal);

        application.markRejected(principal.userId(), reason.trim(), Instant.now(clock));
        LoanApplication saved = loanApplicationRepository.save(application);
        auditService.record(AUDIT_ENTITY_TYPE, saved.getId(), "REJECT", previousStatus.name(), saved.getStatus().name());
        return toResponse(saved);
    }

    @Transactional
    public LoanApplicationResponse cancel(Long id, AuthPrincipal principal) {
        LoanApplication application = requireApplication(id);
        boolean isAdmin = principal != null && principal.roles().contains(RoleName.ADMIN.name());
        if (!isAdmin) {
            CustomerSummary callerCustomer = requireCustomerForUser(principal != null ? principal.userId() : null);
            verifyCustomerOwnership(application, callerCustomer);
        }

        LoanStatus previousStatus = application.getStatus();
        enforceTransition(previousStatus, LoanStatus.CANCELLED, principal);

        application.markCancelled(Instant.now(clock));
        LoanApplication saved = loanApplicationRepository.save(application);
        auditService.record(AUDIT_ENTITY_TYPE, saved.getId(), "CANCEL", previousStatus.name(), saved.getStatus().name());
        return toResponse(saved);
    }

    /**
     * Transitions an APPROVED application to DISBURSED inside the caller's disbursement transaction.
     */
    @Transactional
    public DisbursementApplicationView markDisbursed(Long id, AuthPrincipal principal) {
        LoanApplication application = requireApplication(id);
        LoanStatus previousStatus = application.getStatus();
        enforceTransition(previousStatus, LoanStatus.DISBURSED, principal);

        application.markDisbursed(Instant.now(clock));
        LoanApplication saved = loanApplicationRepository.save(application);
        auditService.record(AUDIT_ENTITY_TYPE, saved.getId(), "DISBURSE", previousStatus.name(), saved.getStatus().name());

        return new DisbursementApplicationView(
                saved.getId(),
                saved.getCustomerId(),
                saved.getProduct().getId(),
                saved.getProduct().getCode(),
                saved.getProduct().getName(),
                saved.getRequestedAmount(),
                saved.getProposedInterestRate(),
                saved.getTenureMonths()
        );
    }

    public record DisbursementApplicationView(
            Long applicationId,
            Long customerId,
            Long productId,
            String productCode,
            String productName,
            BigDecimal principalAmount,
            BigDecimal interestRate,
            Integer tenureMonths
    ) {
    }

    @Transactional(readOnly = true)
    public LoanApplicationResponse getById(Long id, AuthPrincipal principal) {
        LoanApplication application = requireApplication(id);
        verifyReadAccess(application, principal);
        return toResponse(application);
    }

    @Transactional(readOnly = true)
    public List<AuditLogResponse> getHistory(Long id, AuthPrincipal principal) {
        LoanApplication application = requireApplication(id);
        verifyReadAccess(application, principal);
        return auditService.getHistory(AUDIT_ENTITY_TYPE, id);
    }

    private void verifyReadAccess(LoanApplication application, AuthPrincipal principal) {
        if (!isStaff(principal)) {
            CustomerSummary callerCustomer = requireCustomerForUser(principal.userId());
            verifyCustomerOwnership(application, callerCustomer);
        }
    }

    @Transactional(readOnly = true)
    public PagedResponse<LoanApplicationResponse> list(
            AuthPrincipal principal,
            LoanStatus statusFilter,
            Pageable pageable
    ) {
        validateSortFields(pageable);
        Specification<LoanApplication> spec = Specification.where(null);

        if (!isStaff(principal)) {
            CustomerSummary callerCustomer = requireCustomerForUser(principal.userId());
            spec = spec.and((root, query, cb) -> cb.equal(root.get("customerId"), callerCustomer.id()));
        }
        if (statusFilter != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), statusFilter));
        }

        Page<LoanApplicationResponse> page = loanApplicationRepository.findAll(spec, pageable).map(this::toResponse);
        return PagedResponse.from(page);
    }

    private void validateSortFields(Pageable pageable) {
        if (pageable.getPageSize() > 100) {
            throw new BadRequestException("INVALID_PAGE_SIZE", "Page size must not exceed 100");
        }
        pageable.getSort().forEach(order -> {
            if (!ALLOWED_SORT_FIELDS.contains(order.getProperty())) {
                throw new BadRequestException("INVALID_SORT_FIELD", "Unsupported sort field: " + order.getProperty());
            }
        });
    }

    private void validateProductLimits(LoanProduct product, BigDecimal amount, Integer tenureMonths) {
        if (!product.isActive()) {
            throw new BadRequestException("INACTIVE_PRODUCT", "Selected loan product is not active");
        }
        if (amount.compareTo(product.getMinAmount()) < 0 || amount.compareTo(product.getMaxAmount()) > 0) {
            throw new BadRequestException(
                    "PRODUCT_LIMIT_VIOLATION",
                    "Requested amount %s must be between %s and %s"
                            .formatted(amount, product.getMinAmount(), product.getMaxAmount())
            );
        }
        if (tenureMonths < product.getMinTenureMonths() || tenureMonths > product.getMaxTenureMonths()) {
            throw new BadRequestException(
                    "PRODUCT_LIMIT_VIOLATION",
                    "Tenure %d months must be between %d and %d months"
                            .formatted(tenureMonths, product.getMinTenureMonths(), product.getMaxTenureMonths())
            );
        }
    }

    private CustomerSummary requireCustomerForUser(Long userId) {
        return customerQueryService.findByUserId(userId)
                .orElseThrow(() -> new BadRequestException(
                        "CUSTOMER_PROFILE_REQUIRED",
                        "Customer profile must be created before managing loan applications"
                ));
    }

    private LoanProduct requireActiveProduct(Long productId) {
        return loanProductRepository.findByIdAndStatus(productId, LoanProductStatus.ACTIVE)
                .orElseThrow(() -> new NotFoundException("Active loan product not found: " + productId));
    }

    private LoanApplication requireApplication(Long id) {
        return loanApplicationRepository.findWithProductById(id)
                .orElseThrow(() -> new NotFoundException("Loan application not found: " + id));
    }

    private void verifyCustomerOwnership(LoanApplication application, CustomerSummary callerCustomer) {
        if (!application.getCustomerId().equals(callerCustomer.id())) {
            throw new AccessDeniedException("You do not have access to this loan application");
        }
    }

    private void verifyMakerChecker(LoanApplication application, AuthPrincipal approver) {
        CustomerSummary applicant = customerQueryService.findById(application.getCustomerId())
                .orElseThrow(() -> new NotFoundException("Customer profile not found: " + application.getCustomerId()));

        if (approver.userId().equals(applicant.userId())) {
            throw new ForbiddenException(
                    "MAKER_CHECKER_VIOLATION",
                    "Approver cannot be the user who created the application"
            );
        }
        if (approver.userId().equals(application.getReviewerId())) {
            throw new ForbiddenException(
                    "MAKER_CHECKER_VIOLATION",
                    "Approver cannot be the user who reviewed the application"
            );
        }
    }

    private boolean isStaff(AuthPrincipal principal) {
        return principal.roles().stream().anyMatch(STAFF_ROLES::contains);
    }

    private void enforceTransition(LoanStatus from, LoanStatus to, AuthPrincipal principal) {
        List<RoleName> callerRoles = principal.roles().stream()
                .map(this::parseRoleName)
                .filter(Objects::nonNull)
                .toList();

        if (callerRoles.isEmpty()) {
            loanStateMachine.validateTransition(from, to, null);
            return;
        }
        if (callerRoles.size() == 1) {
            loanStateMachine.validateTransition(from, to, callerRoles.get(0));
            return;
        }
        RoleName selectedRole = callerRoles.stream()
                .filter(role -> loanStateMachine.canTransition(from, to, role))
                .findFirst()
                .orElse(callerRoles.get(0));
        loanStateMachine.validateTransition(from, to, selectedRole);
    }

    private RoleName parseRoleName(String roleName) {
        try {
            return RoleName.valueOf(roleName);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private String generateApplicationNumber() {
        return "APP-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
    }

    private LoanApplicationResponse toResponse(LoanApplication app) {
        return new LoanApplicationResponse(
                app.getId(),
                app.getApplicationNumber(),
                app.getCustomerId(),
                app.getProduct().getId(),
                app.getProduct().getCode(),
                app.getProduct().getName(),
                app.getRequestedAmount(),
                app.getTenureMonths(),
                app.getProposedInterestRate(),
                app.getPurpose(),
                app.getStatus().name(),
                app.getReviewedBy(),
                app.getReviewerId(),
                app.getApproverId(),
                app.getKycResult(),
                app.getCreditScore(),
                app.getRejectionReason(),
                app.getSubmittedAt(),
                app.getDecidedAt(),
                app.getVersion(),
                app.getCreatedAt(),
                app.getUpdatedAt()
        );
    }
}
