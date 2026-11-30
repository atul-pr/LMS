package com.truedue.lms.ledger.dto;

import com.truedue.lms.ledger.entity.LedgerAccountType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record TrialBalanceResponse(
        LocalDate fromDate,
        LocalDate toDate,
        BigDecimal totalDebits,
        BigDecimal totalCredits,
        boolean balanced,
        BigDecimal variance,
        List<AccountBalanceRow> accounts
) {

    public record AccountBalanceRow(
            Long accountId,
            String code,
            String name,
            LedgerAccountType accountType,
            Long loanAccountId,
            BigDecimal debitTotal,
            BigDecimal creditTotal,
            BigDecimal netBalance,
            String normalSide
    ) {
    }
}
