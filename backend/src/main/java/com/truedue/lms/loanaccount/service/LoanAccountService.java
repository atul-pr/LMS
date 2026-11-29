package com.truedue.lms.loanaccount.service;

import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.common.exception.NotFoundException;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.customer.service.CustomerQueryService.CustomerSummary;
import com.truedue.lms.loanaccount.dto.EmiScheduleItemResponse;
import com.truedue.lms.loanaccount.dto.LoanAccountResponse;
import com.truedue.lms.loanaccount.entity.LoanAccount;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.loanaccount.repository.EmiInstallmentRepository;
import com.truedue.lms.loanaccount.repository.LoanAccountRepository;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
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

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "createdAt",
            "updatedAt",
            "disbursedAt",
            "dpd",
            "status",
            "id"
    );

    private final LoanAccountRepository loanAccountRepository;
    private final EmiInstallmentRepository emiInstallmentRepository;
    private final CustomerQueryService customerQueryService;

    @Transactional(readOnly = true)
    public PagedResponse<LoanAccountResponse> listAccounts(
            AuthPrincipal principal,
            LoanAccountStatus statusFilter,
            Pageable pageable
    ) {
        validateSortFields(pageable);
        Specification<LoanAccount> spec = Specification.where(null);

        boolean isStaff = principal != null && principal.roles().stream().anyMatch(STAFF_ROLES::contains);
        if (!isStaff) {
            if (principal == null || !principal.roles().contains(RoleName.CUSTOMER.name())) {
                throw new AccessDeniedException("You do not have permission to list loan accounts");
            }
            CustomerSummary customer = customerQueryService.findByUserId(principal.userId())
                    .orElseThrow(() -> new AccessDeniedException("Customer profile not found for current user"));
            spec = spec.and((root, query, cb) -> cb.equal(root.get("customerId"), customer.id()));
        }

        if (statusFilter != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), statusFilter));
        }

        Page<LoanAccountResponse> page = loanAccountRepository.findAll(spec, pageable)
                .map(LoanAccountResponse::from);
        return PagedResponse.from(page);
    }

    private void validateSortFields(Pageable pageable) {
        pageable.getSort().forEach(order -> {
            if (!ALLOWED_SORT_FIELDS.contains(order.getProperty())) {
                throw new BadRequestException("INVALID_SORT_FIELD", "Unsupported sort field: " + order.getProperty());
            }
        });
    }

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
