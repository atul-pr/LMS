package com.truedue.lms.ledger.dto;

import com.truedue.lms.ledger.entity.LedgerAccountType;
import com.truedue.lms.ledger.entity.LedgerEntry;
import com.truedue.lms.ledger.entity.LedgerEntryType;
import java.math.BigDecimal;
import java.time.Instant;

public record LedgerEntryResponse(
        Long id,
        String transactionRef,
        Long accountId,
        String accountCode,
        String accountName,
        LedgerAccountType accountType,
        Long loanAccountId,
        Long repaymentId,
        LedgerEntryType entryType,
        BigDecimal amount,
        String description,
        Instant entryTimestamp
) {

    public static LedgerEntryResponse from(LedgerEntry entry) {
        return new LedgerEntryResponse(
                entry.getId(),
                entry.getTransactionRef(),
                entry.getLedgerAccount().getId(),
                entry.getLedgerAccount().getCode(),
                entry.getLedgerAccount().getName(),
                entry.getLedgerAccount().getAccountType(),
                entry.getLoanAccountId(),
                entry.getRepaymentId(),
                entry.getEntryType(),
                entry.getAmount(),
                entry.getDescription(),
                entry.getEntryTimestamp()
        );
    }
}
