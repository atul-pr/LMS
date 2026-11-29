package com.truedue.lms.ledger.service;

import com.truedue.lms.ledger.entity.LedgerAccount;
import com.truedue.lms.ledger.entity.LedgerEntry;
import com.truedue.lms.ledger.entity.LedgerEntryType;
import java.math.BigDecimal;
import java.util.List;

/**
 * Double-entry accounting service contract guaranteeing balanced, atomic ledger postings.
 */
public interface LedgerService {

    List<LedgerEntry> postTransaction(String reference, List<Line> lines);

    record Line(
            LedgerAccount account,
            LedgerEntryType entryType,
            BigDecimal amount
    ) {
    }
}
