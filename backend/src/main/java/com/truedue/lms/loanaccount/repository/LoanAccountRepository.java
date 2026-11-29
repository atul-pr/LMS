package com.truedue.lms.loanaccount.repository;

import com.truedue.lms.loanaccount.entity.LoanAccount;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LoanAccountRepository extends JpaRepository<LoanAccount, Long> {

    Optional<LoanAccount> findByApplicationId(Long applicationId);

    boolean existsByApplicationId(Long applicationId);
}
