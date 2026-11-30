package com.truedue.lms.loanaccount.service;

import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.exception.ConflictException;
import com.truedue.lms.common.outbox.NotificationOutboxEventHandler;
import com.truedue.lms.common.outbox.OutboxService;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.ledger.entity.LedgerAccount;
import com.truedue.lms.ledger.entity.LedgerEntryType;
import com.truedue.lms.ledger.repository.LedgerAccountRepository;
import com.truedue.lms.ledger.service.LedgerService;
import com.truedue.lms.ledger.service.LedgerService.Line;
import com.truedue.lms.loanaccount.dto.LoanAccountResponse;
import com.truedue.lms.loanaccount.emi.EmiScheduleRow;
import com.truedue.lms.loanaccount.emi.ScheduleGenerator;
import com.truedue.lms.loanaccount.entity.EmiInstallment;
import com.truedue.lms.loanaccount.entity.LoanAccount;
import com.truedue.lms.loanaccount.repository.EmiInstallmentRepository;
import com.truedue.lms.loanaccount.repository.LoanAccountRepository;
import com.truedue.lms.origination.service.LoanApplicationService;
import com.truedue.lms.origination.service.LoanApplicationService.DisbursementApplicationView;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Atomically disburses an approved loan application into a serviced loan account, EMI schedule, and ledger posting.
 */
@Service
public class DisbursementService {

    static final String LOAN_RECEIVABLE_CODE = "LOAN_RECEIVABLE";
    static final String CASH_CODE = "CASH";

    private final LoanApplicationService loanApplicationService;
    private final LoanAccountRepository loanAccountRepository;
    private final EmiInstallmentRepository emiInstallmentRepository;
    private final ScheduleGenerator scheduleGenerator;
    private final LedgerAccountRepository ledgerAccountRepository;
    private final LedgerService ledgerService;
    private final Clock clock;
    private OutboxService outboxService;
    private CustomerQueryService customerQueryService;

    public DisbursementService(
            LoanApplicationService loanApplicationService,
            LoanAccountRepository loanAccountRepository,
            EmiInstallmentRepository emiInstallmentRepository,
            ScheduleGenerator scheduleGenerator,
            LedgerAccountRepository ledgerAccountRepository,
            LedgerService ledgerService,
            Clock clock
    ) {
        this.loanApplicationService = loanApplicationService;
        this.loanAccountRepository = loanAccountRepository;
        this.emiInstallmentRepository = emiInstallmentRepository;
        this.scheduleGenerator = scheduleGenerator;
        this.ledgerAccountRepository = ledgerAccountRepository;
        this.ledgerService = ledgerService;
        this.clock = clock;
    }

    @Autowired(required = false)
    public void setNotificationDependencies(OutboxService outboxService, CustomerQueryService customerQueryService) {
        this.outboxService = outboxService;
        this.customerQueryService = customerQueryService;
    }

    @Transactional
    public LoanAccountResponse disburse(Long applicationId, AuthPrincipal principal) {
        if (loanAccountRepository.existsByApplicationId(applicationId)) {
            throw new ConflictException(
                    "LOAN_ALREADY_DISBURSED",
                    "Loan account already exists for application " + applicationId
            );
        }

        DisbursementApplicationView app = loanApplicationService.markDisbursed(applicationId, principal);

        Instant now = Instant.now(clock);
        LocalDate firstDueDate = LocalDate.ofInstant(now, ZoneOffset.UTC).plusMonths(1);

        List<EmiScheduleRow> scheduleRows = scheduleGenerator.generate(
                app.principalAmount(),
                app.interestRate(),
                app.tenureMonths(),
                firstDueDate
        );

        BigDecimal totalInterest = scheduleRows.stream()
                .map(EmiScheduleRow::interest)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        LoanAccount account = new LoanAccount(
                generateAccountNumber(),
                app.applicationId(),
                app.customerId(),
                app.productId(),
                app.principalAmount(),
                app.interestRate(),
                app.tenureMonths(),
                totalInterest,
                firstDueDate,
                now
        );
        LoanAccount savedAccount = loanAccountRepository.save(account);

        List<EmiInstallment> installments = scheduleRows.stream()
                .map(row -> new EmiInstallment(
                        savedAccount.getId(),
                        row.number(),
                        row.dueDate(),
                        row.principal(),
                        row.interest(),
                        row.emi(),
                        now
                ))
                .toList();
        emiInstallmentRepository.saveAll(installments);

        LedgerAccount loanReceivable = requireLedgerAccount(LOAN_RECEIVABLE_CODE);
        LedgerAccount cash = requireLedgerAccount(CASH_CODE);
        ledgerService.postTransaction(
                savedAccount.getAccountNumber(),
                List.of(
                        new Line(loanReceivable, LedgerEntryType.DEBIT, app.principalAmount()),
                        new Line(cash, LedgerEntryType.CREDIT, app.principalAmount())
                )
        );

        if (outboxService != null) {
            Map<String, Object> disbursedPayload = new LinkedHashMap<>();
            disbursedPayload.put("loanAccountId", savedAccount.getId());
            disbursedPayload.put("accountNumber", savedAccount.getAccountNumber());
            disbursedPayload.put("applicationId", savedAccount.getApplicationId());
            disbursedPayload.put("customerId", savedAccount.getCustomerId());
            disbursedPayload.put("principalAmount", savedAccount.getPrincipalAmount());
            disbursedPayload.put("tenureMonths", savedAccount.getTenureMonths());
            disbursedPayload.put("firstDueDate", firstDueDate.toString());
            disbursedPayload.put("disbursedAt", now.toString());
            if (customerQueryService != null) {
                customerQueryService.findById(savedAccount.getCustomerId()).ifPresent(customer -> {
                    if (customer.email() != null && !customer.email().isBlank()) {
                        disbursedPayload.put("customerEmail", customer.email());
                    }
                    if (customer.fullName() != null && !customer.fullName().isBlank()) {
                        disbursedPayload.put("customerName", customer.fullName());
                    }
                });
            }
            outboxService.enqueue(
                    NotificationOutboxEventHandler.EVENT_LOAN_DISBURSED,
                    savedAccount.getId(),
                    disbursedPayload
            );
        }

        return LoanAccountResponse.from(savedAccount);
    }

    private LedgerAccount requireLedgerAccount(String code) {
        return ledgerAccountRepository.findByCode(code)
                .orElseThrow(() -> new IllegalStateException("Required ledger account missing: " + code));
    }

    private String generateAccountNumber() {
        return "LN-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
    }
}
