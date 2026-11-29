package com.truedue.lms.ledger.repository;

import com.truedue.lms.ledger.entity.LedgerAccount;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LedgerAccountRepository extends JpaRepository<LedgerAccount, Long> {

    Optional<LedgerAccount> findByCode(String code);
}
