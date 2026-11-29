package com.truedue.lms.ledger.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Immutable double-entry ledger line belonging to a balanced transaction reference.
 */
@Entity
@Table(name = "ledger_entries")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transaction_ref", nullable = false, length = 64)
    private String transactionRef;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ledger_account_id", nullable = false)
    private LedgerAccount ledgerAccount;

    @Column(name = "loan_account_id")
    private Long loanAccountId;

    @Column(name = "repayment_id")
    private Long repaymentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, length = 10)
    private LedgerEntryType entryType;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 255)
    private String description;

    @Column(name = "entry_timestamp", nullable = false)
    private Instant entryTimestamp;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public LedgerEntry(
            String transactionRef,
            LedgerAccount ledgerAccount,
            Long loanAccountId,
            Long repaymentId,
            LedgerEntryType entryType,
            BigDecimal amount,
            String description,
            Instant entryTimestamp,
            Instant createdAt
    ) {
        this.transactionRef = transactionRef;
        this.ledgerAccount = ledgerAccount;
        this.loanAccountId = loanAccountId;
        this.repaymentId = repaymentId;
        this.entryType = entryType;
        this.amount = amount;
        this.description = description;
        this.entryTimestamp = entryTimestamp;
        this.createdAt = createdAt;
    }
}
