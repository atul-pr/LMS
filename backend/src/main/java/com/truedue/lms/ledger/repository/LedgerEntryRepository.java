package com.truedue.lms.ledger.repository;

import com.truedue.lms.ledger.entity.LedgerEntry;
import com.truedue.lms.ledger.entity.LedgerEntryType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long>, JpaSpecificationExecutor<LedgerEntry> {

    List<LedgerEntry> findByTransactionRefOrderByIdAsc(String transactionRef);

    List<LedgerEntry> findByLoanAccountIdOrderByEntryTimestampAscIdAsc(Long loanAccountId);

    @Query("""
            SELECT e.ledgerAccount.id AS accountId,
                   e.entryType AS entryType,
                   SUM(e.amount) AS totalAmount
            FROM LedgerEntry e
            GROUP BY e.ledgerAccount.id, e.entryType
            """)
    List<AccountEntrySum> summarizeAll();

    @Query("""
            SELECT e.ledgerAccount.id AS accountId,
                   e.entryType AS entryType,
                   SUM(e.amount) AS totalAmount
            FROM LedgerEntry e
            WHERE e.entryTimestamp >= :fromTs
            GROUP BY e.ledgerAccount.id, e.entryType
            """)
    List<AccountEntrySum> summarizeFrom(@Param("fromTs") Instant fromTs);

    @Query("""
            SELECT e.ledgerAccount.id AS accountId,
                   e.entryType AS entryType,
                   SUM(e.amount) AS totalAmount
            FROM LedgerEntry e
            WHERE e.entryTimestamp < :toExclusive
            GROUP BY e.ledgerAccount.id, e.entryType
            """)
    List<AccountEntrySum> summarizeUntil(@Param("toExclusive") Instant toExclusive);

    @Query("""
            SELECT e.ledgerAccount.id AS accountId,
                   e.entryType AS entryType,
                   SUM(e.amount) AS totalAmount
            FROM LedgerEntry e
            WHERE e.entryTimestamp >= :fromTs
              AND e.entryTimestamp < :toExclusive
            GROUP BY e.ledgerAccount.id, e.entryType
            """)
    List<AccountEntrySum> summarizeBetween(
            @Param("fromTs") Instant fromTs,
            @Param("toExclusive") Instant toExclusive
    );

    default List<AccountEntrySum> summarizeByAccountAndType(Instant fromTs, Instant toExclusive) {
        if (fromTs != null && toExclusive != null) {
            return summarizeBetween(fromTs, toExclusive);
        }
        if (fromTs != null) {
            return summarizeFrom(fromTs);
        }
        if (toExclusive != null) {
            return summarizeUntil(toExclusive);
        }
        return summarizeAll();
    }

    interface AccountEntrySum {
        Long getAccountId();

        LedgerEntryType getEntryType();

        BigDecimal getTotalAmount();
    }
}
