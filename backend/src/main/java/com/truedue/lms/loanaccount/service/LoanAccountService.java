package com.truedue.lms.loanaccount.service;

import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.dto.KeysetPageResponse;
import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.common.exception.NotFoundException;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.customer.service.CustomerQueryService.CustomerSummary;
import com.truedue.lms.loanaccount.dto.EmiScheduleItemResponse;
import com.truedue.lms.loanaccount.dto.ForeclosureQuoteResponse;
import com.truedue.lms.loanaccount.dto.LoanAccountResponse;
import com.truedue.lms.loanaccount.entity.EmiInstallment;
import com.truedue.lms.loanaccount.entity.LoanAccount;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.loanaccount.repository.EmiInstallmentRepository;
import com.truedue.lms.loanaccount.repository.LoanAccountRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Provides role-scoped read access and payoff quotes for disbursed loan accounts and EMI schedules.
 */
@Service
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
    private final Clock clock;

    @Autowired
    public LoanAccountService(
            LoanAccountRepository loanAccountRepository,
            EmiInstallmentRepository emiInstallmentRepository,
            CustomerQueryService customerQueryService,
            Clock clock
    ) {
        this.loanAccountRepository = loanAccountRepository;
        this.emiInstallmentRepository = emiInstallmentRepository;
        this.customerQueryService = customerQueryService;
        this.clock = clock;
    }

    public LoanAccountService(
            LoanAccountRepository loanAccountRepository,
            EmiInstallmentRepository emiInstallmentRepository,
            CustomerQueryService customerQueryService
    ) {
        this(loanAccountRepository, emiInstallmentRepository, customerQueryService, Clock.systemUTC());
    }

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

    @Transactional(readOnly = true)
    public KeysetPageResponse<LoanAccountResponse> listAccountsCursor(
            AuthPrincipal principal,
            LoanAccountStatus statusFilter,
            String cursor,
            int size
    ) {
        if (size < 1 || size > 100) {
            throw new BadRequestException("INVALID_PAGE_SIZE", "size must be between 1 and 100");
        }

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
        if (cursor != null && !cursor.isBlank()) {
            CursorPosition position = decodeCursor(cursor);
            spec = spec.and((root, query, cb) -> cb.and(
                    cb.lessThanOrEqualTo(root.get("createdAt"), position.createdAt()),
                    cb.or(
                            cb.lessThan(root.get("createdAt"), position.createdAt()),
                            cb.lessThan(root.get("id"), position.id())
                    )
            ));
        }

        List<LoanAccount> fetched = loanAccountRepository.findBy(
                spec,
                q -> q.sortBy(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")))
                        .limit(size + 1)
                        .all()
        );
        boolean hasNext = fetched.size() > size;
        List<LoanAccount> pageRows = hasNext ? fetched.subList(0, size) : fetched;

        String nextCursor = null;
        if (hasNext && !pageRows.isEmpty()) {
            LoanAccount last = pageRows.get(pageRows.size() - 1);
            nextCursor = encodeCursor(last.getCreatedAt(), last.getId());
        }

        List<LoanAccountResponse> items = pageRows.stream()
                .map(LoanAccountResponse::from)
                .toList();
        return new KeysetPageResponse<>(items, nextCursor, hasNext, items.size());
    }

    private String encodeCursor(Instant createdAt, Long id) {
        String raw = createdAt.toString() + "|" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private CursorPosition decodeCursor(String token) {
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(token), StandardCharsets.UTF_8);
            String[] parts = decoded.split("\\|");
            if (parts.length != 2) {
                throw new IllegalArgumentException("Unexpected cursor format");
            }
            return new CursorPosition(Instant.parse(parts[0]), Long.parseLong(parts[1]));
        } catch (RuntimeException ex) {
            throw new BadRequestException("INVALID_CURSOR", "Malformed keyset cursor");
        }
    }

    private record CursorPosition(Instant createdAt, Long id) {
    }

    private void validateSortFields(Pageable pageable) {
        if (pageable.getPageSize() > 100) {
            throw new BadRequestException("INVALID_PAGE_SIZE", "Page size must not exceed 100");
        }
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

    @Transactional(readOnly = true)
    public ForeclosureQuoteResponse getForeclosureQuote(Long accountId, AuthPrincipal principal) {
        LoanAccount account = requireAuthorizedAccount(accountId, principal);
        List<EmiInstallment> installments = emiInstallmentRepository
                .findByLoanAccountIdOrderByInstallmentNumberAsc(account.getId());
        return ForeclosureQuoteCalculator.calculate(account, installments, Instant.now(clock));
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
