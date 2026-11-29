package com.truedue.lms.ledger.service;

import com.truedue.lms.ledger.entity.LedgerEntry;
import com.truedue.lms.ledger.repository.LedgerEntryRepository;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Atomic double-entry ledger posting service stub.
 */
@Service
@RequiredArgsConstructor
public class DoubleEntryLedgerService implements LedgerService {

    private final LedgerEntryRepository ledgerEntryRepository;
    private final Clock clock;

    @Override
    @Transactional
    public List<LedgerEntry> postTransaction(String reference, List<Line> lines) {
        // TODO: Validate reference is non-blank and lines is non-empty (at least 2 lines).
        // TODO: Verify every line has a non-null account, entryType, and amount > 0 (scaled to 2 decimals).
        // TODO: Sum all DEBIT amounts and all CREDIT amounts; throw BadRequestException if debits != credits.
        // TODO: Persist each line as a LedgerEntry in the same transaction so any failure rolls back all lines.
        throw new UnsupportedOperationException("TODO: implement DoubleEntryLedgerService.postTransaction");
    }
}
