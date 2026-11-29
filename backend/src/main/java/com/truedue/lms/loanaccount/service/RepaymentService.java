package com.truedue.lms.loanaccount.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.truedue.lms.audit.service.AuditService;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.common.exception.ConflictException;
import com.truedue.lms.common.exception.NotFoundException;
import com.truedue.lms.common.exception.UnprocessableEntityException;
import com.truedue.lms.common.outbox.NotificationOutboxEventHandler;
import com.truedue.lms.common.outbox.OutboxService;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.customer.service.CustomerQueryService.CustomerSummary;
import com.truedue.lms.ledger.entity.LedgerAccount;
import com.truedue.lms.ledger.entity.LedgerEntryType;
import com.truedue.lms.ledger.repository.LedgerAccountRepository;
import com.truedue.lms.ledger.service.LedgerService;
import com.truedue.lms.ledger.service.LedgerService.Line;
import com.truedue.lms.loanaccount.dto.CreateRepaymentRequest;
import com.truedue.lms.loanaccount.dto.RepaymentResponse;
import com.truedue.lms.loanaccount.entity.EmiInstallment;
import com.truedue.lms.loanaccount.entity.EmiInstallmentStatus;
import com.truedue.lms.loanaccount.entity.IdempotencyRecord;
import com.truedue.lms.loanaccount.entity.LoanAccount;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.loanaccount.entity.PaymentMethod;
import com.truedue.lms.loanaccount.entity.Repayment;
import com.truedue.lms.loanaccount.entity.RepaymentStatus;
import com.truedue.lms.loanaccount.repository.EmiInstallmentRepository;
import com.truedue.lms.loanaccount.repository.IdempotencyRecordRepository;
import com.truedue.lms.loanaccount.repository.LoanAccountRepository;
import com.truedue.lms.loanaccount.repository.RepaymentRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Processes loan repayments under pessimistic account locking with idempotency,
 * oldest-first interest-then-principal allocation, balanced ledger posting, and auditing.
 */
@Service
@RequiredArgsConstructor
public class RepaymentService {

    static final String CASH_CODE = "CASH";
    static final String LOAN_RECEIVABLE_CODE = "LOAN_RECEIVABLE";
    static final String INTEREST_INCOME_CODE = "INTEREST_INCOME";
    static final Duration IDEMPOTENCY_TTL = Duration.ofHours(24);
    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 128;

    private static final Set<String> STAFF_ROLES = Set.of(
            RoleName.LOAN_OFFICER.name(),
            RoleName.APPROVER.name(),
            RoleName.ADMIN.name()
    );

    private final LoanAccountRepository loanAccountRepository;
    private final EmiInstallmentRepository emiInstallmentRepository;
    private final RepaymentRepository repaymentRepository;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final CustomerQueryService customerQueryService;
    private final LedgerAccountRepository ledgerAccountRepository;
    private final LedgerService ledgerService;
    private final AuditService auditService;
    private final OutboxService outboxService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    /**
     * Records a repayment on the target loan account atomically and idempotently.
     */
    @Transactional
    public RepaymentResult recordRepayment(
            Long loanAccountId,
            String idempotencyKey,
            CreateRepaymentRequest request,
            AuthPrincipal principal
    ) {
        String normalizedKey = validateIdempotencyKey(idempotencyKey);
        BigDecimal normalizedAmount = normalizeAmount(request);
        PaymentMethod paymentMethod = resolvePaymentMethod(request);
        String requestPath = "/api/loan-accounts/" + loanAccountId + "/repayments";
        String requestHash = hashRequest(normalizedAmount, paymentMethod);

        Optional<IdempotencyRecord> fastReplay = idempotencyRecordRepository.findByIdempotencyKey(normalizedKey);
        if (fastReplay.isPresent()) {
            LoanAccount accountForAuth = loanAccountRepository.findById(loanAccountId)
                    .orElseThrow(() -> new NotFoundException("Loan account not found: " + loanAccountId));
            assertCanAccessAccount(accountForAuth, principal);
            return replayOrThrow(fastReplay.get(), requestPath, requestHash);
        }

        LoanAccount account = loanAccountRepository.findByIdForUpdate(loanAccountId)
                .orElseThrow(() -> new NotFoundException("Loan account not found: " + loanAccountId));
        assertCanAccessAccount(account, principal);

        Optional<IdempotencyRecord> postLockReplay = idempotencyRecordRepository.findByIdempotencyKey(normalizedKey);
        if (postLockReplay.isPresent()) {
            return replayOrThrow(postLockReplay.get(), requestPath, requestHash);
        }

        if (account.getStatus() == LoanAccountStatus.CLOSED
                || account.getStatus() == LoanAccountStatus.WRITTEN_OFF) {
            throw new ConflictException(
                    "LOAN_ACCOUNT_CLOSED",
                    "Repayments cannot be posted to a " + account.getStatus().name() + " loan account"
            );
        }

        List<EmiInstallment> installments = emiInstallmentRepository
                .findByLoanAccountIdOrderByInstallmentNumberAsc(account.getId());

        BigDecimal scheduleRemaining = installments.stream()
                .map(EmiInstallment::remainingTotal)
                .reduce(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP), BigDecimal::add);
        BigDecimal totalOutstanding = account.totalOutstanding().min(scheduleRemaining);

        if (normalizedAmount.compareTo(totalOutstanding) > 0) {
            throw new BadRequestException(
                    "OVERPAYMENT_NOT_ALLOWED",
                    "Repayment amount " + normalizedAmount + " exceeds outstanding balance " + totalOutstanding
            );
        }

        Instant now = Instant.now(clock);
        AllocationSummary allocation = allocateInstallments(installments, normalizedAmount, now);
        LocalDate nextDueDate = findNextDueDate(installments);

        Map<String, Object> oldSnapshot = Map.of(
                "status", account.getStatus().name(),
                "outstandingPrincipal", account.getOutstandingPrincipal(),
                "outstandingInterest", account.getOutstandingInterest()
        );

        account.applyPayment(
                allocation.principalPaid(),
                allocation.interestPaid(),
                nextDueDate,
                now
        );

        emiInstallmentRepository.saveAll(installments);
        LoanAccount savedAccount = loanAccountRepository.save(account);

        String paymentReference = generatePaymentReference();
        Repayment savedRepayment = repaymentRepository.save(new Repayment(
                savedAccount.getId(),
                allocation.firstInstallmentId(),
                normalizedAmount,
                allocation.principalPaid(),
                allocation.interestPaid(),
                paymentReference,
                paymentMethod,
                RepaymentStatus.COMPLETED,
                now
        ));

        postLedgerEntries(paymentReference, normalizedAmount, allocation);

        Map<String, Object> newSnapshot = Map.of(
                "repaymentId", savedRepayment.getId(),
                "paymentReference", paymentReference,
                "amount", normalizedAmount,
                "principalComponent", allocation.principalPaid(),
                "interestComponent", allocation.interestPaid(),
                "status", savedAccount.getStatus().name(),
                "outstandingPrincipal", savedAccount.getOutstandingPrincipal(),
                "outstandingInterest", savedAccount.getOutstandingInterest()
        );
        auditService.record(
                "LOAN_ACCOUNT",
                savedAccount.getId(),
                "REPAYMENT_POSTED",
                oldSnapshot,
                newSnapshot
        );
        outboxService.enqueue(
                NotificationOutboxEventHandler.EVENT_REPAYMENT_RECEIVED,
                savedAccount.getId(),
                newSnapshot
        );

        RepaymentResponse response = RepaymentResponse.from(
                savedRepayment,
                savedAccount.getOutstandingPrincipal(),
                savedAccount.getOutstandingInterest(),
                savedAccount.getStatus()
        );

        idempotencyRecordRepository.save(new IdempotencyRecord(
                normalizedKey,
                principal != null ? principal.userId() : null,
                requestPath,
                requestHash,
                HttpStatus.CREATED.value(),
                serializeResponse(response),
                now.plus(IDEMPOTENCY_TTL),
                now
        ));

        return new RepaymentResult(HttpStatus.CREATED.value(), response);
    }

    private AllocationSummary allocateInstallments(
            List<EmiInstallment> installments,
            BigDecimal paymentAmount,
            Instant now
    ) {
        BigDecimal remaining = paymentAmount;
        BigDecimal totalInterest = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalPrincipal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        Long firstInstallmentId = null;

        for (EmiInstallment installment : installments) {
            if (remaining.compareTo(BigDecimal.ZERO) == 0) {
                break;
            }
            if (installment.getStatus() == EmiInstallmentStatus.PAID
                    || installment.remainingTotal().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            if (firstInstallmentId == null) {
                firstInstallmentId = installment.getId();
            }

            EmiInstallment.Allocation step = installment.applyPayment(remaining, now);
            totalInterest = totalInterest.add(step.interestApplied());
            totalPrincipal = totalPrincipal.add(step.principalApplied());
            remaining = remaining
                    .subtract(step.interestApplied())
                    .subtract(step.principalApplied());
        }

        if (remaining.compareTo(BigDecimal.ZERO) > 0) {
            throw new BadRequestException(
                    "OVERPAYMENT_NOT_ALLOWED",
                    "Repayment amount exceeds unpaid schedule balance"
            );
        }

        return new AllocationSummary(firstInstallmentId, totalInterest, totalPrincipal);
    }

    private LocalDate findNextDueDate(List<EmiInstallment> installments) {
        return installments.stream()
                .filter(item -> item.getStatus() != EmiInstallmentStatus.PAID)
                .map(EmiInstallment::getDueDate)
                .findFirst()
                .orElse(null);
    }

    private void postLedgerEntries(
            String paymentReference,
            BigDecimal totalAmount,
            AllocationSummary allocation
    ) {
        LedgerAccount cashAccount = findLedgerAccount(CASH_CODE);
        LedgerAccount receivableAccount = findLedgerAccount(LOAN_RECEIVABLE_CODE);
        LedgerAccount interestIncomeAccount = findLedgerAccount(INTEREST_INCOME_CODE);

        List<Line> lines = new ArrayList<>();
        lines.add(new Line(cashAccount, LedgerEntryType.DEBIT, totalAmount));
        if (allocation.principalPaid().compareTo(BigDecimal.ZERO) > 0) {
            lines.add(new Line(receivableAccount, LedgerEntryType.CREDIT, allocation.principalPaid()));
        }
        if (allocation.interestPaid().compareTo(BigDecimal.ZERO) > 0) {
            lines.add(new Line(interestIncomeAccount, LedgerEntryType.CREDIT, allocation.interestPaid()));
        }
        ledgerService.postTransaction(paymentReference, lines);
    }

    private LedgerAccount findLedgerAccount(String code) {
        return ledgerAccountRepository.findByCode(code)
                .orElseThrow(() -> new IllegalStateException("Required ledger account missing: " + code));
    }

    private void assertCanAccessAccount(LoanAccount account, AuthPrincipal principal) {
        boolean isStaff = principal != null && principal.roles().stream().anyMatch(STAFF_ROLES::contains);
        if (isStaff) {
            return;
        }
        if (principal == null || !principal.roles().contains(RoleName.CUSTOMER.name())) {
            throw new AccessDeniedException("You do not have permission to repay this loan account");
        }
        CustomerSummary customer = customerQueryService.findByUserId(principal.userId())
                .orElseThrow(() -> new AccessDeniedException("Customer profile not found for current user"));
        if (!account.getCustomerId().equals(customer.id())) {
            throw new AccessDeniedException("Customers can only repay their own loan accounts");
        }
    }

    private String validateIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BadRequestException("INVALID_IDEMPOTENCY_KEY", "Idempotency-Key header is required");
        }
        String trimmed = idempotencyKey.trim();
        if (trimmed.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new BadRequestException(
                    "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key must not exceed " + MAX_IDEMPOTENCY_KEY_LENGTH + " characters"
            );
        }
        return trimmed;
    }

    private BigDecimal normalizeAmount(CreateRepaymentRequest request) {
        if (request == null || request.amount() == null) {
            throw new BadRequestException("INVALID_REPAYMENT_AMOUNT", "Repayment amount is required");
        }
        BigDecimal scaled = request.amount().setScale(2, RoundingMode.HALF_UP);
        if (scaled.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("INVALID_REPAYMENT_AMOUNT", "Repayment amount must be positive");
        }
        return scaled;
    }

    private PaymentMethod resolvePaymentMethod(CreateRepaymentRequest request) {
        return request.paymentMethod() != null ? request.paymentMethod() : PaymentMethod.MANUAL;
    }

    private String hashRequest(BigDecimal amount, PaymentMethod paymentMethod) {
        String canonical = paymentMethod.name() + ":" + amount.toPlainString();
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private RepaymentResult replayOrThrow(
            IdempotencyRecord existing,
            String requestPath,
            String requestHash
    ) {
        if (!existing.getRequestPath().equals(requestPath)
                || !existing.getRequestHash().equals(requestHash)) {
            throw new UnprocessableEntityException(
                    "IDEMPOTENCY_KEY_CONFLICT",
                    "Idempotency-Key was already used with a different request payload"
            );
        }
        int status = existing.getResponseStatus() != null
                ? existing.getResponseStatus()
                : HttpStatus.CREATED.value();
        return new RepaymentResult(status, deserializeResponse(existing.getResponseBody()));
    }

    private String serializeResponse(RepaymentResponse response) {
        try {
            return objectMapper.writeValueAsString(response);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize repayment response", ex);
        }
    }

    private RepaymentResponse deserializeResponse(String payload) {
        try {
            return objectMapper.readValue(payload, RepaymentResponse.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to deserialize cached repayment response", ex);
        }
    }

    private String generatePaymentReference() {
        return "PAY-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
    }

    private record AllocationSummary(
            Long firstInstallmentId,
            BigDecimal interestPaid,
            BigDecimal principalPaid
    ) {
    }

    public record RepaymentResult(int statusCode, RepaymentResponse response) {
    }
}
