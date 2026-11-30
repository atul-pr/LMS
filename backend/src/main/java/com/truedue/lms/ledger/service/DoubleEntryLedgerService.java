package com.truedue.lms.ledger.service;

import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.ledger.entity.LedgerEntry;
import com.truedue.lms.ledger.entity.LedgerEntryType;
import com.truedue.lms.ledger.repository.LedgerEntryRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Atomic double-entry ledger posting service.
 */
@Service
@RequiredArgsConstructor
public class DoubleEntryLedgerService implements LedgerService {

    private final LedgerEntryRepository ledgerEntryRepository;
    private final Clock clock;

    @Override
    @Transactional
    public List<LedgerEntry> postTransaction(String reference, List<Line> lines) {
        if (reference == null || reference.isBlank()) {
            throw new BadRequestException("INVALID_LEDGER_REFERENCE", "Transaction reference is required");
        }
        if (lines == null || lines.size() < 2) {
            throw new BadRequestException("INVALID_LEDGER_LINES", "At least two ledger lines are required");
        }

        String normalizedRef = reference.trim();
        Instant now = Instant.now(clock);
        BigDecimal totalDebits = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalCredits = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        List<LedgerEntry> pendingEntries = new ArrayList<>(lines.size());

        for (Line line : lines) {
            if (line == null || line.account() == null || line.entryType() == null || line.amount() == null) {
                throw new BadRequestException(
                        "INVALID_LEDGER_LINE",
                        "Each ledger line requires account, entryType, and amount"
                );
            }
            BigDecimal scaledAmount = line.amount().setScale(2, RoundingMode.HALF_UP);
            if (scaledAmount.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BadRequestException(
                        "INVALID_LEDGER_AMOUNT",
                        "Ledger entry amount must be strictly positive"
                );
            }

            if (line.entryType() == LedgerEntryType.DEBIT) {
                totalDebits = totalDebits.add(scaledAmount);
            } else {
                totalCredits = totalCredits.add(scaledAmount);
            }

            pendingEntries.add(new LedgerEntry(
                    normalizedRef,
                    line.account(),
                    line.account().getLoanAccountId(),
                    null,
                    line.entryType(),
                    scaledAmount,
                    line.entryType().name() + " " + normalizedRef,
                    now,
                    now
            ));
        }

        if (totalDebits.compareTo(totalCredits) != 0) {
            throw new BadRequestException(
                    "UNBALANCED_LEDGER_TRANSACTION",
                    "Debits (%s) must equal credits (%s) for transaction %s"
                            .formatted(totalDebits, totalCredits, normalizedRef)
            );
        }

        List<LedgerEntry> savedEntries = new ArrayList<>(pendingEntries.size());
        for (LedgerEntry entry : pendingEntries) {
            savedEntries.add(ledgerEntryRepository.save(entry));
        }
        return savedEntries;
    }
}
