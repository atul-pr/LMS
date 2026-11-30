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
import com.truedue.lms.loanaccount.dto.ForeclosureQuoteResponse;
import com.truedue.lms.loanaccount.dto.RepaymentResponse;
import com.truedue.lms.loanaccount.emi.EmiCalculator;
import com.truedue.lms.loanaccount.emi.EmiScheduleRow;
import com.truedue.lms.loanaccount.emi.ReducingBalanceEmiCalculator;
import com.truedue.lms.loanaccount.emi.ReducingBalanceScheduleGenerator;
import com.truedue.lms.loanaccount.emi.ScheduleGenerator;
import com.truedue.lms.loanaccount.entity.EmiInstallment;
import com.truedue.lms.loanaccount.entity.EmiInstallmentStatus;
import com.truedue.lms.loanaccount.entity.IdempotencyRecord;
import com.truedue.lms.loanaccount.entity.LoanAccount;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.loanaccount.entity.PaymentMethod;
import com.truedue.lms.loanaccount.entity.Repayment;
import com.truedue.lms.loanaccount.entity.RepaymentMode;
import com.truedue.lms.loanaccount.entity.RepaymentStatus;
import com.truedue.lms.loanaccount.repository.EmiInstallmentRepository;
import com.truedue.lms.loanaccount.repository.IdempotencyRecordRepository;
import com.truedue.lms.loanaccount.repository.LoanAccountRepository;
import com.truedue.lms.loanaccount.repository.RepaymentRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Processes loan repayments under pessimistic account locking with idempotency,
 * regular/foreclosure/part-prepayment modes, balanced ledger posting, and auditing.
 */
@Service
public class RepaymentService {

    static final String CASH_CODE = "CASH";
    static final String LOAN_RECEIVABLE_CODE = "LOAN_RECEIVABLE";
    static final String INTEREST_INCOME_CODE = "INTEREST_INCOME";
    static final String PENALTY_RECEIVABLE_CODE = "PENALTY_RECEIVABLE";
    static final Duration IDEMPOTENCY_TTL = Duration.ofHours(24);
    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 128;
    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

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
    private final EmiCalculator emiCalculator;
    private final ScheduleGenerator scheduleGenerator;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private MeterRegistry meterRegistry;

    @Autowired(required = false)
    public void setMeterRegistry(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Autowired
    public RepaymentService(
            LoanAccountRepository loanAccountRepository,
            EmiInstallmentRepository emiInstallmentRepository,
            RepaymentRepository repaymentRepository,
            IdempotencyRecordRepository idempotencyRecordRepository,
            CustomerQueryService customerQueryService,
            LedgerAccountRepository ledgerAccountRepository,
            LedgerService ledgerService,
            AuditService auditService,
            OutboxService outboxService,
            EmiCalculator emiCalculator,
            ScheduleGenerator scheduleGenerator,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.loanAccountRepository = loanAccountRepository;
        this.emiInstallmentRepository = emiInstallmentRepository;
        this.repaymentRepository = repaymentRepository;
        this.idempotencyRecordRepository = idempotencyRecordRepository;
        this.customerQueryService = customerQueryService;
        this.ledgerAccountRepository = ledgerAccountRepository;
        this.ledgerService = ledgerService;
        this.auditService = auditService;
        this.outboxService = outboxService;
        this.emiCalculator = emiCalculator;
        this.scheduleGenerator = scheduleGenerator;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public RepaymentService(
            LoanAccountRepository loanAccountRepository,
            EmiInstallmentRepository emiInstallmentRepository,
            RepaymentRepository repaymentRepository,
            IdempotencyRecordRepository idempotencyRecordRepository,
            CustomerQueryService customerQueryService,
            LedgerAccountRepository ledgerAccountRepository,
            LedgerService ledgerService,
            AuditService auditService,
            OutboxService outboxService,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this(
                loanAccountRepository,
                emiInstallmentRepository,
                repaymentRepository,
                idempotencyRecordRepository,
                customerQueryService,
                ledgerAccountRepository,
                ledgerService,
                auditService,
                outboxService,
                new ReducingBalanceEmiCalculator(),
                new ReducingBalanceScheduleGenerator(new ReducingBalanceEmiCalculator()),
                objectMapper,
                clock
        );
    }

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
        RepaymentMode mode = resolveMode(request);
        Timer.Sample sample = meterRegistry != null ? Timer.start(meterRegistry) : null;
        String outcome = "success";
        try {
            return executeRecordRepayment(loanAccountId, idempotencyKey, request, principal, mode);
        } catch (RuntimeException ex) {
            outcome = "error";
            throw ex;
        } finally {
            if (sample != null && meterRegistry != null) {
                sample.stop(meterRegistry.timer("truedue.repayment.duration", "mode", mode.name(), "outcome", outcome));
            }
        }
    }

    private RepaymentResult executeRecordRepayment(
            Long loanAccountId,
            String idempotencyKey,
            CreateRepaymentRequest request,
            AuthPrincipal principal,
            RepaymentMode mode
    ) {
        String normalizedKey = validateIdempotencyKey(idempotencyKey);
        BigDecimal normalizedAmount = normalizeAmount(request);
        PaymentMethod paymentMethod = resolvePaymentMethod(request);
        String requestPath = "/api/loan-accounts/" + loanAccountId + "/repayments";
        String requestHash = hashRequest(normalizedAmount, paymentMethod, mode);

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

        Instant now = Instant.now(clock);
        List<EmiInstallment> installments = emiInstallmentRepository
                .findByLoanAccountIdOrderByInstallmentNumberAsc(account.getId());

        Map<String, Object> oldSnapshot = Map.of(
                "status", account.getStatus().name(),
                "outstandingPrincipal", account.getOutstandingPrincipal(),
                "outstandingInterest", account.getOutstandingInterest(),
                "accruedPenalty", account.getAccruedPenalty()
        );

        AllocationSummary allocation = switch (mode) {
            case REGULAR -> processRegularPayment(account, installments, normalizedAmount, now);
            case FORECLOSURE -> processForeclosure(account, installments, normalizedAmount, now);
            case PART_PREPAYMENT_REDUCE_EMI, PART_PREPAYMENT_REDUCE_TENURE ->
                    processPartPrepayment(account, installments, normalizedAmount, mode, now);
        };

        LoanAccount savedAccount = loanAccountRepository.save(account);
        String paymentReference = generatePaymentReference();
        Repayment savedRepayment = repaymentRepository.save(new Repayment(
                savedAccount.getId(),
                allocation.firstInstallmentId(),
                normalizedAmount,
                allocation.principalPaid(),
                allocation.interestPaid(),
                allocation.penaltyPaid(),
                mode,
                paymentReference,
                paymentMethod,
                RepaymentStatus.COMPLETED,
                now
        ));

        postLedgerEntries(paymentReference, normalizedAmount, allocation);

        Map<String, Object> newSnapshot = Map.ofEntries(
                Map.entry("repaymentId", savedRepayment.getId()),
                Map.entry("paymentReference", paymentReference),
                Map.entry("mode", mode.name()),
                Map.entry("amount", normalizedAmount),
                Map.entry("principalComponent", allocation.principalPaid()),
                Map.entry("interestComponent", allocation.interestPaid()),
                Map.entry("penaltyComponent", allocation.penaltyPaid()),
                Map.entry("status", savedAccount.getStatus().name()),
                Map.entry("outstandingPrincipal", savedAccount.getOutstandingPrincipal()),
                Map.entry("outstandingInterest", savedAccount.getOutstandingInterest()),
                Map.entry("accruedPenalty", savedAccount.getAccruedPenalty())
        );
        auditService.record(
                "LOAN_ACCOUNT",
                savedAccount.getId(),
                "REPAYMENT_POSTED",
                oldSnapshot,
                newSnapshot
        );
        Map<String, Object> outboxPayload = new LinkedHashMap<>(newSnapshot);
        customerQueryService.findById(savedAccount.getCustomerId()).ifPresent(customer -> {
            if (customer.email() != null && !customer.email().isBlank()) {
                outboxPayload.put("customerEmail", customer.email());
            }
            if (customer.fullName() != null && !customer.fullName().isBlank()) {
                outboxPayload.put("customerName", customer.fullName());
            }
        });
        outboxService.enqueue(
                NotificationOutboxEventHandler.EVENT_REPAYMENT_RECEIVED,
                savedAccount.getId(),
                outboxPayload
        );

        RepaymentResponse response = RepaymentResponse.from(
                savedRepayment,
                savedAccount.getOutstandingPrincipal(),
                savedAccount.getOutstandingInterest(),
                savedAccount.getAccruedPenalty(),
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

    private AllocationSummary processRegularPayment(
            LoanAccount account,
            List<EmiInstallment> installments,
            BigDecimal normalizedAmount,
            Instant now
    ) {
        BigDecimal scheduleRemaining = installments.stream()
                .map(EmiInstallment::remainingTotal)
                .reduce(ZERO_MONEY, BigDecimal::add);
        BigDecimal maxPayable = account.totalOutstanding().min(scheduleRemaining.add(account.getAccruedPenalty()));

        if (normalizedAmount.compareTo(maxPayable) > 0) {
            throw new BadRequestException(
                    "OVERPAYMENT_NOT_ALLOWED",
                    "Repayment amount " + normalizedAmount + " exceeds outstanding balance " + maxPayable
            );
        }

        BigDecimal penaltyPaid = normalizedAmount.min(account.getAccruedPenalty()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal remainingAfterPenalty = normalizedAmount.subtract(penaltyPaid);

        AllocationSummary installmentAllocation = allocateInstallments(installments, remainingAfterPenalty, now);
        LocalDate nextDueDate = findNextDueDate(installments);
        account.applyPayment(
                installmentAllocation.principalPaid(),
                installmentAllocation.interestPaid(),
                penaltyPaid,
                nextDueDate,
                now
        );
        emiInstallmentRepository.saveAll(installments);

        return new AllocationSummary(
                installmentAllocation.firstInstallmentId(),
                installmentAllocation.interestPaid(),
                installmentAllocation.principalPaid(),
                penaltyPaid
        );
    }

    private AllocationSummary processForeclosure(
            LoanAccount account,
            List<EmiInstallment> installments,
            BigDecimal normalizedAmount,
            Instant now
    ) {
        ForeclosureQuoteResponse quote = ForeclosureQuoteCalculator.calculate(account, installments, now);
        if (normalizedAmount.compareTo(quote.totalPayoffAmount()) != 0) {
            throw new BadRequestException(
                    "INVALID_FORECLOSURE_AMOUNT",
                    "Foreclosure payment (%s) must equal exact payoff quote (%s)"
                            .formatted(normalizedAmount, quote.totalPayoffAmount())
            );
        }

        BigDecimal remainingInterestToAllocate = quote.accruedInterestDue();
        Long firstInstallmentId = null;

        for (EmiInstallment installment : installments) {
            if (installment.getStatus() == EmiInstallmentStatus.PAID) {
                continue;
            }
            if (firstInstallmentId == null) {
                firstInstallmentId = installment.getId();
            }
            BigDecimal rowUnpaidInterest = installment.remainingInterest().max(BigDecimal.ZERO);
            BigDecimal interestApplied = remainingInterestToAllocate.min(rowUnpaidInterest);
            remainingInterestToAllocate = remainingInterestToAllocate.subtract(interestApplied);
            installment.settleByForeclosure(installment.getInterestPaid().add(interestApplied), now);
        }

        account.applyForeclosure(
                quote.outstandingPrincipal(),
                quote.accruedInterestDue(),
                quote.accruedPenaltyDue(),
                now
        );
        emiInstallmentRepository.saveAll(installments);

        return new AllocationSummary(
                firstInstallmentId,
                quote.accruedInterestDue(),
                quote.outstandingPrincipal(),
                quote.accruedPenaltyDue()
        );
    }

    private AllocationSummary processPartPrepayment(
            LoanAccount account,
            List<EmiInstallment> installments,
            BigDecimal normalizedAmount,
            RepaymentMode mode,
            Instant now
    ) {
        BigDecimal penaltyPaid = normalizedAmount.min(account.getAccruedPenalty()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal available = normalizedAmount.subtract(penaltyPaid);
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);

        BigDecimal interestPaid = ZERO_MONEY;
        BigDecimal principalPaid = ZERO_MONEY;
        Long firstInstallmentId = null;
        List<EmiInstallment> touchedInstallments = new ArrayList<>();
        List<EmiInstallment> cleanFutureInstallments = new ArrayList<>();

        for (EmiInstallment installment : installments) {
            if (installment.getStatus() == EmiInstallmentStatus.PAID) {
                continue;
            }
            if (firstInstallmentId == null) {
                firstInstallmentId = installment.getId();
            }
            boolean hasExistingPayment = installment.getPrincipalPaid().compareTo(BigDecimal.ZERO) > 0
                    || installment.getInterestPaid().compareTo(BigDecimal.ZERO) > 0;
            boolean dueOrOverdue = !installment.getDueDate().isAfter(today);

            if (hasExistingPayment || dueOrOverdue) {
                BigDecimal stepPay = available.min(installment.remainingTotal());
                if (stepPay.compareTo(BigDecimal.ZERO) > 0) {
                    EmiInstallment.Allocation step = installment.applyPayment(stepPay, now);
                    interestPaid = interestPaid.add(step.interestApplied());
                    principalPaid = principalPaid.add(step.principalApplied());
                    available = available.subtract(stepPay);
                }
                if (installment.remainingTotal().compareTo(BigDecimal.ZERO) > 0) {
                    throw new BadRequestException(
                            "SETTLE_CURRENT_INSTALLMENT_FIRST",
                            "Part-prepayment must first cover accrued penalty and any due or partial installments"
                    );
                }
                touchedInstallments.add(installment);
            } else {
                cleanFutureInstallments.add(installment);
            }
        }

        if (available.compareTo(BigDecimal.ZERO) <= 0 || cleanFutureInstallments.isEmpty()) {
            throw new BadRequestException(
                    "INSUFFICIENT_PREPAYMENT",
                    "Part-prepayment amount must leave positive principal reduction across future installments"
            );
        }

        BigDecimal futurePrincipal = cleanFutureInstallments.stream()
                .map(EmiInstallment::getPrincipalDue)
                .reduce(ZERO_MONEY, BigDecimal::add);

        if (available.compareTo(futurePrincipal) >= 0) {
            throw new BadRequestException(
                    "USE_FORECLOSURE",
                    "Prepayment covers full remaining principal; use FORECLOSURE mode to close the loan"
            );
        }

        BigDecimal newFuturePrincipal = futurePrincipal.subtract(available).setScale(2, RoundingMode.HALF_UP);
        principalPaid = principalPaid.add(available).setScale(2, RoundingMode.HALF_UP);

        EmiInstallment firstClean = cleanFutureInstallments.get(0);
        int startInstallmentNum = firstClean.getInstallmentNumber();
        LocalDate firstFutureDueDate = firstClean.getDueDate();
        int remainingTenure = cleanFutureInstallments.size();

        int targetTenure = mode == RepaymentMode.PART_PREPAYMENT_REDUCE_EMI
                ? remainingTenure
                : resolveReducedTenure(
                        newFuturePrincipal,
                        account.getInterestRate(),
                        remainingTenure,
                        firstClean.getTotalDue()
                );

        List<EmiScheduleRow> regeneratedRows = scheduleGenerator.generate(
                newFuturePrincipal,
                account.getInterestRate(),
                targetTenure,
                firstFutureDueDate
        );

        if (!touchedInstallments.isEmpty()) {
            emiInstallmentRepository.saveAll(touchedInstallments);
        }
        emiInstallmentRepository.deleteAllByLoanAccountIdAndInstallmentNumberGreaterThanEqual(
                account.getId(),
                startInstallmentNum
        );
        emiInstallmentRepository.flush();

        List<EmiInstallment> rebuiltInstallments = new ArrayList<>(regeneratedRows.size());
        BigDecimal newRemainingInterest = ZERO_MONEY;
        for (int idx = 0; idx < regeneratedRows.size(); idx++) {
            EmiScheduleRow row = regeneratedRows.get(idx);
            rebuiltInstallments.add(new EmiInstallment(
                    account.getId(),
                    startInstallmentNum + idx,
                    row.dueDate(),
                    row.principal(),
                    row.interest(),
                    row.emi(),
                    now
            ));
            newRemainingInterest = newRemainingInterest.add(row.interest());
        }
        emiInstallmentRepository.saveAll(rebuiltInstallments);

        account.applyPrepaymentAndReamortize(
                principalPaid,
                interestPaid,
                penaltyPaid,
                newRemainingInterest.setScale(2, RoundingMode.HALF_UP),
                targetTenure,
                firstFutureDueDate,
                now
        );

        return new AllocationSummary(firstInstallmentId, interestPaid, principalPaid, penaltyPaid);
    }

    private int resolveReducedTenure(
            BigDecimal newPrincipal,
            BigDecimal annualRate,
            int maxTenure,
            BigDecimal previousEmi
    ) {
        for (int months = 1; months < maxTenure; months++) {
            BigDecimal candidateEmi = emiCalculator.calculate(newPrincipal, annualRate, months);
            if (candidateEmi.compareTo(previousEmi) <= 0) {
                return months;
            }
        }
        return maxTenure;
    }

    private AllocationSummary allocateInstallments(
            List<EmiInstallment> installments,
            BigDecimal paymentAmount,
            Instant now
    ) {
        BigDecimal remaining = paymentAmount;
        BigDecimal totalInterest = ZERO_MONEY;
        BigDecimal totalPrincipal = ZERO_MONEY;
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

        return new AllocationSummary(firstInstallmentId, totalInterest, totalPrincipal, ZERO_MONEY);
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
        if (allocation.penaltyPaid().compareTo(BigDecimal.ZERO) > 0) {
            LedgerAccount penaltyReceivableAccount = findLedgerAccount(PENALTY_RECEIVABLE_CODE);
            lines.add(new Line(penaltyReceivableAccount, LedgerEntryType.CREDIT, allocation.penaltyPaid()));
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

    private RepaymentMode resolveMode(CreateRepaymentRequest request) {
        return request.mode() != null ? request.mode() : RepaymentMode.REGULAR;
    }

    private String hashRequest(BigDecimal amount, PaymentMethod paymentMethod, RepaymentMode mode) {
        String canonical = mode.name() + ":" + paymentMethod.name() + ":" + amount.toPlainString();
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
            BigDecimal principalPaid,
            BigDecimal penaltyPaid
    ) {
    }

    public record RepaymentResult(int statusCode, RepaymentResponse response) {
    }
}
