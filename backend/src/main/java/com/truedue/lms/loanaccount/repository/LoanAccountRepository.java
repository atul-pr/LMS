package com.truedue.lms.loanaccount.repository;

import com.truedue.lms.loanaccount.entity.LoanAccount;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LoanAccountRepository
        extends JpaRepository<LoanAccount, Long>, JpaSpecificationExecutor<LoanAccount> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select la from LoanAccount la where la.id = :id")
    Optional<LoanAccount> findByIdForUpdate(@Param("id") Long id);

    Optional<LoanAccount> findByApplicationId(Long applicationId);

    boolean existsByApplicationId(Long applicationId);

    boolean existsByCustomerIdAndStatusIn(Long customerId, Collection<LoanAccountStatus> statuses);
}
