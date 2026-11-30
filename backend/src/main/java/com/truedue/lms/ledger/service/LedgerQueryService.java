package com.truedue.lms.ledger.service;

import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.ledger.dto.LedgerEntryResponse;
import com.truedue.lms.ledger.dto.TrialBalanceResponse;
import com.truedue.lms.ledger.dto.TrialBalanceResponse.AccountBalanceRow;
import com.truedue.lms.ledger.entity.LedgerAccount;
import com.truedue.lms.ledger.entity.LedgerAccountType;
import com.truedue.lms.ledger.entity.LedgerEntry;
import com.truedue.lms.ledger.entity.LedgerEntryType;
import com.truedue.lms.ledger.repository.LedgerAccountRepository;
import com.truedue.lms.ledger.repository.LedgerEntryRepository;
import com.truedue.lms.ledger.repository.LedgerEntryRepository.AccountEntrySum;
import jakarta.persistence.criteria.JoinType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Provides General Ledger entry queries and double-entry Trial Balance verification for accounting reporting.
 */
@Service
@RequiredArgsConstructor
public class LedgerQueryService {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("entryTimestamp", "id", "amount", "transactionRef");

    private final LedgerAccountRepository ledgerAccountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    @Transactional(readOnly = true)
    public TrialBalanceResponse getTrialBalance(LocalDate from, LocalDate to) {
        DateWindow window = resolveDateWindow(from, to);

        List<LedgerAccount> accounts = ledgerAccountRepository.findAll(Sort.by(Sort.Order.asc("code")));
        List<AccountEntrySum> sums = ledgerEntryRepository.summarizeByAccountAndType(
                window.fromTs(),
                window.toExclusive()
        );

        Map<Long, EnumMap<LedgerEntryType, BigDecimal>> totalsByAccount = new HashMap<>();
        for (AccountEntrySum sum : sums) {
            EnumMap<LedgerEntryType, BigDecimal> byType = totalsByAccount.computeIfAbsent(
                    sum.getAccountId(),
                    ignored -> new EnumMap<>(LedgerEntryType.class)
            );
            byType.put(sum.getEntryType(), scaleMoney(sum.getTotalAmount()));
        }

        BigDecimal totalDebits = ZERO;
        BigDecimal totalCredits = ZERO;
        List<AccountBalanceRow> rows = new ArrayList<>(accounts.size());

        for (LedgerAccount account : accounts) {
            EnumMap<LedgerEntryType, BigDecimal> byType = totalsByAccount.get(account.getId());
            BigDecimal debitTotal = byType != null ? byType.getOrDefault(LedgerEntryType.DEBIT, ZERO) : ZERO;
            BigDecimal creditTotal = byType != null ? byType.getOrDefault(LedgerEntryType.CREDIT, ZERO) : ZERO;

            boolean debitNormal = isDebitNormal(account.getAccountType());
            BigDecimal netBalance = debitNormal
                    ? debitTotal.subtract(creditTotal)
                    : creditTotal.subtract(debitTotal);

            totalDebits = totalDebits.add(debitTotal);
            totalCredits = totalCredits.add(creditTotal);

            rows.add(new AccountBalanceRow(
                    account.getId(),
                    account.getCode(),
                    account.getName(),
                    account.getAccountType(),
                    account.getLoanAccountId(),
                    debitTotal,
                    creditTotal,
                    scaleMoney(netBalance),
                    debitNormal ? "DEBIT" : "CREDIT"
            ));
        }

        BigDecimal scaledDebits = scaleMoney(totalDebits);
        BigDecimal scaledCredits = scaleMoney(totalCredits);
        BigDecimal variance = scaleMoney(scaledDebits.subtract(scaledCredits));
        boolean balanced = variance.compareTo(ZERO) == 0;

        return new TrialBalanceResponse(
                from,
                to,
                scaledDebits,
                scaledCredits,
                balanced,
                variance,
                rows
        );
    }

    @Transactional(readOnly = true)
    public PagedResponse<LedgerEntryResponse> listEntries(
            LocalDate from,
            LocalDate to,
            String accountCode,
            Long loanAccountId,
            String transactionRef,
            Pageable pageable
    ) {
        DateWindow window = resolveDateWindow(from, to);
        Pageable sanitizedPageable = sanitizePageable(pageable);

        Specification<LedgerEntry> spec = (root, query, cb) -> {
            if (query != null && query.getResultType() != Long.class && query.getResultType() != long.class) {
                root.fetch("ledgerAccount", JoinType.INNER);
            }
            return cb.conjunction();
        };

        if (window.fromTs() != null) {
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("entryTimestamp"), window.fromTs()));
        }
        if (window.toExclusive() != null) {
            spec = spec.and((root, query, cb) -> cb.lessThan(root.get("entryTimestamp"), window.toExclusive()));
        }
        if (accountCode != null && !accountCode.isBlank()) {
            String normalizedCode = accountCode.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("ledgerAccount").get("code"), normalizedCode));
        }
        if (loanAccountId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("loanAccountId"), loanAccountId));
        }
        if (transactionRef != null && !transactionRef.isBlank()) {
            String normalizedRef = transactionRef.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("transactionRef"), normalizedRef));
        }

        Page<LedgerEntryResponse> page = ledgerEntryRepository.findAll(spec, sanitizedPageable)
                .map(LedgerEntryResponse::from);
        return PagedResponse.from(page);
    }

    private DateWindow resolveDateWindow(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("INVALID_DATE_RANGE", "from date must not be after to date");
        }
        Instant fromTs = from != null ? from.atStartOfDay(ZoneOffset.UTC).toInstant() : null;
        Instant toExclusive = to != null ? to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant() : null;
        return new DateWindow(fromTs, toExclusive);
    }

    private Pageable sanitizePageable(Pageable pageable) {
        if (pageable.getPageSize() > 100) {
            throw new BadRequestException("INVALID_PAGE_SIZE", "Page size must not exceed 100");
        }
        pageable.getSort().forEach(order -> {
            if (!ALLOWED_SORT_FIELDS.contains(order.getProperty())) {
                throw new BadRequestException("INVALID_SORT_FIELD", "Unsupported sort field: " + order.getProperty());
            }
        });
        Sort effectiveSort = pageable.getSort().isSorted()
                ? pageable.getSort()
                : Sort.by(Sort.Order.desc("entryTimestamp"), Sort.Order.desc("id"));
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), effectiveSort);
    }

    private boolean isDebitNormal(LedgerAccountType type) {
        return type == LedgerAccountType.ASSET || type == LedgerAccountType.EXPENSE;
    }

    private BigDecimal scaleMoney(BigDecimal value) {
        return value == null ? ZERO : value.setScale(2, RoundingMode.HALF_UP);
    }

    private record DateWindow(Instant fromTs, Instant toExclusive) {
    }
}
