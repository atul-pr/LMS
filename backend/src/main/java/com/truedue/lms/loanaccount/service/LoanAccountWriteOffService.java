package com.truedue.lms.loanaccount.service;

import com.truedue.lms.audit.service.AuditService;
import com.truedue.lms.common.exception.ConflictException;
import com.truedue.lms.common.exception.NotFoundException;
import com.truedue.lms.ledger.entity.LedgerAccount;
import com.truedue.lms.ledger.entity.LedgerEntryType;
import com.truedue.lms.ledger.repository.LedgerAccountRepository;
import com.truedue.lms.ledger.service.LedgerService;
import com.truedue.lms.ledger.service.LedgerService.Line;
import com.truedue.lms.loanaccount.dto.LoanAccountResponse;
import com.truedue.lms.loanaccount.entity.LoanAccount;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.loanaccount.repository.LoanAccountRepository;
import com.truedue.lms.monitoring.domain.OverdueClassification;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transitions delinquent NPA loan accounts to WRITTEN_OFF with audit trail and balanced ledger postings.
 */
@Service
@RequiredArgsConstructor
public class LoanAccountWriteOffService {

    static final String WRITE_OFF_EXPENSE_CODE = "WRITE_OFF_EXPENSE";
    static final String LOAN_RECEIVABLE_CODE = "LOAN_RECEIVABLE";
    static final String PENALTY_RECEIVABLE_CODE = "PENALTY_RECEIVABLE";

    private final LoanAccountRepository loanAccountRepository;
    private final LedgerAccountRepository ledgerAccountRepository;
    private final LedgerService ledgerService;
    private final AuditService auditService;
    private final Clock clock;

    @Transactional
    public LoanAccountResponse writeOff(Long loanAccountId, String reason) {
        LoanAccount account = loanAccountRepository.findByIdForUpdate(loanAccountId)
                .orElseThrow(() -> new NotFoundException("Loan account not found: " + loanAccountId));

        if (account.getStatus() != LoanAccountStatus.DELINQUENT
                || account.getClassification() != OverdueClassification.NPA) {
            throw new ConflictException(
                    "WRITE_OFF_NOT_ALLOWED",
                    "Only DELINQUENT accounts classified as NPA can be written off"
            );
        }

        BigDecimal principalToWriteOff = account.getOutstandingPrincipal();
        BigDecimal penaltyToWriteOff = account.getAccruedPenalty();
        BigDecimal totalWriteOff = principalToWriteOff.add(penaltyToWriteOff);
        String trimmedReason = reason.trim();
        Instant now = Instant.now(clock);

        Map<String, Object> oldSnapshot = Map.of(
                "status", account.getStatus().name(),
                "classification", account.getClassification().name(),
                "outstandingPrincipal", principalToWriteOff,
                "outstandingInterest", account.getOutstandingInterest(),
                "accruedPenalty", penaltyToWriteOff
        );

        if (totalWriteOff.compareTo(BigDecimal.ZERO) > 0) {
            LedgerAccount expenseAccount = requireLedgerAccount(WRITE_OFF_EXPENSE_CODE);
            List<Line> lines = new ArrayList<>();
            lines.add(new Line(expenseAccount, LedgerEntryType.DEBIT, totalWriteOff));
            if (principalToWriteOff.compareTo(BigDecimal.ZERO) > 0) {
                lines.add(new Line(
                        requireLedgerAccount(LOAN_RECEIVABLE_CODE),
                        LedgerEntryType.CREDIT,
                        principalToWriteOff
                ));
            }
            if (penaltyToWriteOff.compareTo(BigDecimal.ZERO) > 0) {
                lines.add(new Line(
                        requireLedgerAccount(PENALTY_RECEIVABLE_CODE),
                        LedgerEntryType.CREDIT,
                        penaltyToWriteOff
                ));
            }
            ledgerService.postTransaction("WO-" + account.getAccountNumber(), lines);
        }

        account.markWrittenOff(trimmedReason, now);
        LoanAccount saved = loanAccountRepository.save(account);

        Map<String, Object> newSnapshot = Map.of(
                "status", saved.getStatus().name(),
                "writeOffReason", trimmedReason,
                "writtenOffPrincipal", principalToWriteOff,
                "writtenOffPenalty", penaltyToWriteOff,
                "writtenOffAt", now.toString()
        );
        auditService.record("LOAN_ACCOUNT", saved.getId(), "ACCOUNT_WRITTEN_OFF", oldSnapshot, newSnapshot);
        return LoanAccountResponse.from(saved);
    }

    private LedgerAccount requireLedgerAccount(String code) {
        return ledgerAccountRepository.findByCode(code)
                .orElseThrow(() -> new IllegalStateException("Required ledger account missing: " + code));
    }
}
