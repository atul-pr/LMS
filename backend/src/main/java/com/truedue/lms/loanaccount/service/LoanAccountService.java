package com.truedue.lms.loanaccount.service;

import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.exception.NotFoundException;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.customer.service.CustomerQueryService.CustomerSummary;
import com.truedue.lms.loanaccount.dto.EmiScheduleItemResponse;
import com.truedue.lms.loanaccount.dto.LoanAccountResponse;
import com.truedue.lms.loanaccount.entity.LoanAccount;
import com.truedue.lms.loanaccount.repository.EmiInstallmentRepository;
import com.truedue.lms.loanaccount.repository.LoanAccountRepository;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Provides role-scoped read access to disbursed loan accounts and their EMI schedules.
 */
@Service
@RequiredArgsConstructor
public class LoanAccountService {

    private static final Set<String> STAFF_ROLES = Set.of(
            RoleName.LOAN_OFFICER.name(),
            RoleName.APPROVER.name(),
            RoleName.ADMIN.name()
    );

    private final LoanAccountRepository loanAccountRepository;
    private final EmiInstallmentRepository emiInstallmentRepository;
    private final CustomerQueryService customerQueryService;

    @Transactional(readOnly = true)
    public LoanAccountResponse getAccount(Long accountId, AuthPrincipal principal) {
        return LoanAccountResponse.from(requireAuthorizedAccount(accountId, principal));
    }

    @Transactional(readOnly = true)
    public List<EmiScheduleItemResponse> getSchedule(Long accountId, AuthPrincipal principal) {
        LoanAccount account = requireAuthorizedAccount(accountId, principal);
        return emiInstallmentRepository.findByLoanAccountIdOrderByInstallmentNumberAsc(account.getId())
                .stream()
                .map(EmiScheduleItemResponse::from)
                .toList();
    }

    private LoanAccount requireAuthorizedAccount(Long accountId, AuthPrincipal principal) {
        LoanAccount account = loanAccountRepository.findById(accountId)
                .orElseThrow(() -> new NotFoundException("Loan account not found: " + accountId));

        boolean isStaff = principal != null && principal.roles().stream().anyMatch(STAFF_ROLES::contains);
        if (isStaff) {
            return account;
        }

        if (principal == null || !principal.roles().contains(RoleName.CUSTOMER.name())) {
            throw new AccessDeniedException("You do not have permission to view this loan account");
        }

        CustomerSummary customer = customerQueryService.findByUserId(principal.userId())
                .orElseThrow(() -> new AccessDeniedException("Customer profile not found for current user"));
        if (!account.getCustomerId().equals(customer.id())) {
            throw new AccessDeniedException("Customers can only view their own loan accounts");
        }
        return account;
    }
}
