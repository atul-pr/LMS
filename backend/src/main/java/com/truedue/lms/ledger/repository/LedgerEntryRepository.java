package com.truedue.lms.ledger.repository;

import com.truedue.lms.ledger.entity.LedgerEntry;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    List<LedgerEntry> findByTransactionRefOrderByIdAsc(String transactionRef);

    List<LedgerEntry> findByLoanAccountIdOrderByEntryTimestampAscIdAsc(Long loanAccountId);
}
