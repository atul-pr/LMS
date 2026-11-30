package com.truedue.lms.loanaccount.repository;

import com.truedue.lms.loanaccount.entity.EmiInstallment;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmiInstallmentRepository extends JpaRepository<EmiInstallment, Long> {

    List<EmiInstallment> findByLoanAccountIdOrderByInstallmentNumberAsc(Long loanAccountId);

    void deleteAllByLoanAccountIdAndInstallmentNumberGreaterThanEqual(
            Long loanAccountId,
            Integer installmentNumber
    );
}
