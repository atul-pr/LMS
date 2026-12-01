package com.truedue.lms.loanaccount.service;

import com.truedue.lms.auth.service.ActiveLoanExposureLookup;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.loanaccount.repository.LoanAccountRepository;
import java.util.EnumSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Checks whether an auth user is linked to a borrower holding ACTIVE or DELINQUENT loans.
 */
@Component
@RequiredArgsConstructor
public class LoanAccountExposureLookup implements ActiveLoanExposureLookup {

    private static final Set<LoanAccountStatus> BLOCKING_STATUSES =
            EnumSet.of(LoanAccountStatus.ACTIVE, LoanAccountStatus.DELINQUENT);

    private final CustomerQueryService customerQueryService;
    private final LoanAccountRepository loanAccountRepository;

    @Override
    @Transactional(readOnly = true)
    public boolean hasActiveLoansForUser(Long userId) {
        if (userId == null) {
            return false;
        }
        return customerQueryService.findByUserId(userId)
                .map(customer -> loanAccountRepository.existsByCustomerIdAndStatusIn(
                        customer.id(),
                        BLOCKING_STATUSES
                ))
                .orElse(false);
    }
}
