package com.truedue.lms.loanaccount.repository;

import com.truedue.lms.loanaccount.entity.Repayment;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RepaymentRepository extends JpaRepository<Repayment, Long> {

    List<Repayment> findByLoanAccountIdOrderByIdAsc(Long loanAccountId);
}
