package com.truedue.lms.monitoring.service;

import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.monitoring.domain.OverdueClassification;
import com.truedue.lms.monitoring.dto.BucketMetricResponse;
import com.truedue.lms.monitoring.dto.MonitoringSummaryResponse;
import com.truedue.lms.monitoring.dto.RiskyAccountResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Executes portfolio monitoring aggregations and top-N overdue queries via direct SQL without loading entities.
 */
@Service
@RequiredArgsConstructor
public class MonitoringQueryService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    private static final String SUMMARY_SQL = """
            WITH overdue_per_account AS (
                SELECT
                    es.loan_account_id,
                    COALESCE(SUM(es.total_due - es.principal_paid - es.interest_paid), 0) AS overdue_amount
                FROM emi_schedule es
                WHERE es.status <> 'PAID'
                  AND es.due_date < ?
                GROUP BY es.loan_account_id
            )
            SELECT
                COUNT(*) AS total_accounts,
                COALESCE(SUM(la.outstanding_principal + la.outstanding_interest), 0) AS total_outstanding,
                COALESCE(SUM(COALESCE(o.overdue_amount, 0)), 0) AS overdue_amount,
                COALESCE(SUM(CASE WHEN la.classification = 'NPA' THEN 1 ELSE 0 END), 0) AS npa_count
            FROM loan_accounts la
            LEFT JOIN overdue_per_account o ON o.loan_account_id = la.id
            WHERE la.status IN ('ACTIVE', 'DELINQUENT')
            """;

    private static final String BUCKETS_SQL = """
            SELECT
                la.classification,
                COUNT(*) AS account_count,
                COALESCE(SUM(la.outstanding_principal + la.outstanding_interest), 0) AS outstanding_amount
            FROM loan_accounts la
            WHERE la.status IN ('ACTIVE', 'DELINQUENT')
            GROUP BY la.classification
            """;

    private static final String RISKY_ACCOUNTS_SQL = """
            WITH overdue_per_account AS (
                SELECT
                    es.loan_account_id,
                    COALESCE(SUM(es.total_due - es.principal_paid - es.interest_paid), 0) AS overdue_amount
                FROM emi_schedule es
                WHERE es.status <> 'PAID'
                  AND es.due_date < ?
                GROUP BY es.loan_account_id
            )
            SELECT
                la.id AS loan_account_id,
                la.account_number,
                la.customer_id,
                la.dpd,
                la.classification,
                la.status,
                (la.outstanding_principal + la.outstanding_interest) AS total_outstanding,
                COALESCE(o.overdue_amount, 0) AS overdue_amount,
                la.next_due_date,
                ROW_NUMBER() OVER (
                    ORDER BY la.dpd DESC, COALESCE(o.overdue_amount, 0) DESC, la.id ASC
                ) AS risk_rank,
                COUNT(*) OVER () AS total_count
            FROM loan_accounts la
            LEFT JOIN overdue_per_account o ON o.loan_account_id = la.id
            WHERE la.status IN ('ACTIVE', 'DELINQUENT')
              AND la.dpd >= ?
            ORDER BY la.dpd DESC, COALESCE(o.overdue_amount, 0) DESC, la.id ASC
            LIMIT ? OFFSET ?
            """;

    private static final String RISKY_COUNT_FALLBACK_SQL = """
            SELECT COUNT(*)
            FROM loan_accounts la
            WHERE la.status IN ('ACTIVE', 'DELINQUENT')
              AND la.dpd >= ?
            """;

    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;

    @Transactional(readOnly = true)
    public MonitoringSummaryResponse getSummary() {
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        return jdbcTemplate.queryForObject(
                SUMMARY_SQL,
                (rs, rowNum) -> {
                    long totalAccounts = rs.getLong("total_accounts");
                    BigDecimal totalOutstanding = scaleMoney(rs.getBigDecimal("total_outstanding"));
                    BigDecimal overdueAmount = scaleMoney(rs.getBigDecimal("overdue_amount"));
                    long npaCount = rs.getLong("npa_count");
                    BigDecimal npaPercentage = totalAccounts == 0
                            ? ZERO_MONEY
                            : BigDecimal.valueOf(npaCount)
                                    .multiply(ONE_HUNDRED)
                                    .divide(BigDecimal.valueOf(totalAccounts), 2, RoundingMode.HALF_UP);
                    return new MonitoringSummaryResponse(
                            totalAccounts,
                            totalOutstanding,
                            overdueAmount,
                            npaCount,
                            npaPercentage
                    );
                },
                Date.valueOf(today)
        );
    }

    @Transactional(readOnly = true)
    public List<BucketMetricResponse> getBuckets() {
        Map<OverdueClassification, BucketMetricResponse> byClass =
                new EnumMap<>(OverdueClassification.class);

        jdbcTemplate.query(BUCKETS_SQL, rs -> {
            OverdueClassification classification =
                    OverdueClassification.valueOf(rs.getString("classification"));
            long count = rs.getLong("account_count");
            BigDecimal outstanding = scaleMoney(rs.getBigDecimal("outstanding_amount"));
            byClass.put(classification, new BucketMetricResponse(classification, count, outstanding));
        });

        return Arrays.stream(OverdueClassification.values())
                .map(classification -> byClass.getOrDefault(
                        classification,
                        new BucketMetricResponse(classification, 0L, ZERO_MONEY)
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public PagedResponse<RiskyAccountResponse> getRiskyAccounts(int page, int size, int minDpd) {
        if (page < 0) {
            throw new BadRequestException("INVALID_PAGE", "page must be non-negative");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BadRequestException(
                    "INVALID_PAGE_SIZE",
                    "size must be between 1 and " + MAX_PAGE_SIZE
            );
        }
        if (minDpd < 0) {
            throw new BadRequestException("INVALID_MIN_DPD", "minDpd must be non-negative");
        }

        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        long offset = (long) page * size;

        List<RiskyRow> rows = jdbcTemplate.query(
                RISKY_ACCOUNTS_SQL,
                ps -> {
                    ps.setDate(1, Date.valueOf(today));
                    ps.setInt(2, minDpd);
                    ps.setInt(3, size);
                    ps.setLong(4, offset);
                },
                (rs, rowNum) -> {
                    Date nextDueSql = rs.getDate("next_due_date");
                    return new RiskyRow(
                            new RiskyAccountResponse(
                                    rs.getLong("risk_rank"),
                                    rs.getLong("loan_account_id"),
                                    rs.getString("account_number"),
                                    rs.getLong("customer_id"),
                                    rs.getInt("dpd"),
                                    OverdueClassification.valueOf(rs.getString("classification")),
                                    LoanAccountStatus.valueOf(rs.getString("status")),
                                    scaleMoney(rs.getBigDecimal("total_outstanding")),
                                    scaleMoney(rs.getBigDecimal("overdue_amount")),
                                    nextDueSql != null ? nextDueSql.toLocalDate() : null
                            ),
                            rs.getLong("total_count")
                    );
                }
        );

        long totalElements;
        if (!rows.isEmpty()) {
            totalElements = rows.get(0).totalCount();
        } else if (page == 0) {
            totalElements = 0L;
        } else {
            Long fallbackCount = jdbcTemplate.queryForObject(
                    RISKY_COUNT_FALLBACK_SQL,
                    Long.class,
                    minDpd
            );
            totalElements = fallbackCount != null ? fallbackCount : 0L;
        }

        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / size);
        boolean first = page == 0;
        boolean last = totalPages == 0 || page >= totalPages - 1;

        List<RiskyAccountResponse> content = rows.stream()
                .map(RiskyRow::response)
                .toList();

        return new PagedResponse<>(
                content,
                page,
                size,
                totalElements,
                totalPages,
                first,
                last
        );
    }

    private BigDecimal scaleMoney(BigDecimal value) {
        return value == null ? ZERO_MONEY : value.setScale(2, RoundingMode.HALF_UP);
    }

    private record RiskyRow(RiskyAccountResponse response, long totalCount) {
    }
}
