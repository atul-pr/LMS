package com.truedue.lms.common.seed;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Generates realistic bulk loan accounts (~100,000) and EMI schedule rows (~1,000,000)
 * via JDBC batch updates for local PostgreSQL benchmarking.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PerformanceSeedService {

    private static final int BATCH_SIZE = 2000;
    private static final String ACCOUNT_PREFIX = "LN-PERF-";

    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;

    public SeedSummary seedDataset(int targetAccounts, int installmentsPerAccount) {
        Integer existingCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM loan_accounts WHERE account_number LIKE 'LN-PERF-%'",
                Integer.class
        );
        if (existingCount != null && existingCount >= targetAccounts) {
            log.info("Performance dataset already present ({} accounts); skipping.", existingCount);
            return new SeedSummary(0, 0, 0);
        }

        Instant now = Instant.now(clock);
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        Timestamp nowTs = Timestamp.from(now);

        Long productId = ensureSeedProduct(nowTs);
        List<Long> customerIds = ensureSeedCustomers(Math.min(1000, targetAccounts), nowTs);

        int existing = existingCount != null ? existingCount : 0;
        int toCreate = targetAccounts - existing;
        long startNanos = System.nanoTime();

        insertApplicationsBatch(existing, toCreate, customerIds, productId, nowTs);
        insertAccountsBatch(existing, toCreate, today, nowTs);
        long totalEmis = insertEmisBatch(existing, toCreate, installmentsPerAccount, today, nowTs);

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        log.info(
                "Seeded {} loan accounts and {} EMI schedule rows in {} ms",
                toCreate, totalEmis, elapsedMs
        );
        return new SeedSummary(toCreate, totalEmis, elapsedMs);
    }

    private Long ensureSeedProduct(Timestamp nowTs) {
        List<Long> ids = jdbcTemplate.queryForList(
                "SELECT id FROM loan_products ORDER BY id ASC LIMIT 1",
                Long.class
        );
        if (!ids.isEmpty()) {
            return ids.get(0);
        }
        jdbcTemplate.update(
                """
                INSERT INTO loan_products (
                    code, name, min_amount, max_amount, interest_rate,
                    processing_fee_rate, min_tenure_months, max_tenure_months,
                    status, created_at, updated_at
                ) VALUES ('PL-PERF', 'Perf Benchmark Loan', 1000.00, 1000000.00, 12.0000, 1.0000, 6, 60, 'ACTIVE', ?, ?)
                """,
                nowTs, nowTs
        );
        return jdbcTemplate.queryForObject(
                "SELECT id FROM loan_products WHERE code = 'PL-PERF'",
                Long.class
        );
    }

    private List<Long> ensureSeedCustomers(int targetCustomers, Timestamp nowTs) {
        List<Long> existing = jdbcTemplate.queryForList(
                "SELECT id FROM customers ORDER BY id ASC LIMIT ?",
                Long.class,
                targetCustomers
        );
        if (existing.size() >= targetCustomers) {
            return existing;
        }

        int missing = targetCustomers - existing.size();
        int offset = existing.size();
        jdbcTemplate.batchUpdate(
                """
                INSERT INTO users (email, password_hash, full_name, status, failed_login_attempts, created_at, updated_at)
                VALUES (?, '$2a$10$perfDummyHashNotForLogin000000000000000000000000000000', ?, 'ACTIVE', 0, ?, ?)
                """,
                new BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(PreparedStatement ps, int i) throws SQLException {
                        int seq = offset + i + 1;
                        ps.setString(1, "perf.cust." + seq + "@truedue.test");
                        ps.setString(2, "Perf Customer " + seq);
                        ps.setTimestamp(3, nowTs);
                        ps.setTimestamp(4, nowTs);
                    }

                    @Override
                    public int getBatchSize() {
                        return missing;
                    }
                }
        );

        List<Long> perfUserIds = jdbcTemplate.queryForList(
                """
                SELECT u.id
                FROM users u
                WHERE u.email LIKE 'perf.cust.%'
                  AND NOT EXISTS (SELECT 1 FROM customers c WHERE c.user_id = u.id)
                ORDER BY u.id ASC
                """,
                Long.class
        );

        jdbcTemplate.batchUpdate(
                """
                INSERT INTO customers (
                    user_id, full_name, email, phone, national_id_masked,
                    date_of_birth, monthly_income, credit_score, kyc_status, created_at, updated_at
                ) VALUES (?, ?, ?, ?, 'XXXX-PERF-0001', DATE '1990-01-15', 75000.00, 740, 'VERIFIED', ?, ?)
                """,
                new BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(PreparedStatement ps, int i) throws SQLException {
                        int seq = offset + i + 1;
                        ps.setLong(1, perfUserIds.get(i));
                        ps.setString(2, "Perf Customer " + seq);
                        ps.setString(3, "perf.cust." + seq + "@truedue.test");
                        ps.setString(4, String.format("90000%05d", seq));
                        ps.setTimestamp(5, nowTs);
                        ps.setTimestamp(6, nowTs);
                    }

                    @Override
                    public int getBatchSize() {
                        return perfUserIds.size();
                    }
                }
        );

        return jdbcTemplate.queryForList(
                "SELECT id FROM customers ORDER BY id ASC LIMIT ?",
                Long.class,
                targetCustomers
        );
    }

    private void insertApplicationsBatch(
            int startIndex,
            int count,
            List<Long> customerIds,
            Long productId,
            Timestamp nowTs
    ) {
        String sql = """
                INSERT INTO loan_applications (
                    application_number, customer_id, product_id,
                    requested_amount, tenure_months, proposed_interest_rate,
                    purpose, status, submitted_at, decided_at, version, created_at, updated_at
                ) VALUES (?, ?, ?, 10000.00, 10, 12.0000, 'Performance benchmark loan', 'DISBURSED', ?, ?, 0, ?, ?)
                """;

        for (int batchStart = 0; batchStart < count; batchStart += BATCH_SIZE) {
            int chunkSize = Math.min(BATCH_SIZE, count - batchStart);
            int base = startIndex + batchStart;
            jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
                @Override
                public void setValues(PreparedStatement ps, int i) throws SQLException {
                    int seq = base + i + 1;
                    ps.setString(1, "APP-PERF-" + seq);
                    ps.setLong(2, customerIds.get((seq - 1) % customerIds.size()));
                    ps.setLong(3, productId);
                    ps.setTimestamp(4, nowTs);
                    ps.setTimestamp(5, nowTs);
                    ps.setTimestamp(6, nowTs);
                    ps.setTimestamp(7, nowTs);
                }

                @Override
                public int getBatchSize() {
                    return chunkSize;
                }
            });
        }
    }

    private void insertAccountsBatch(int startIndex, int count, LocalDate today, Timestamp nowTs) {
        List<AppCustomerPair> apps = jdbcTemplate.query(
                """
                SELECT id, customer_id, product_id
                FROM loan_applications
                WHERE application_number LIKE 'APP-PERF-%'
                ORDER BY id ASC
                LIMIT ? OFFSET ?
                """,
                ps -> {
                    ps.setInt(1, count);
                    ps.setInt(2, startIndex);
                },
                (rs, rowNum) -> new AppCustomerPair(
                        rs.getLong("id"),
                        rs.getLong("customer_id"),
                        rs.getLong("product_id")
                )
        );

        String sql = """
                INSERT INTO loan_accounts (
                    account_number, application_id, customer_id, product_id,
                    principal_amount, interest_rate, tenure_months,
                    outstanding_principal, outstanding_interest,
                    dpd, classification, status, disbursed_at, next_due_date,
                    version, created_at, updated_at
                ) VALUES (?, ?, ?, ?, 10000.00, 12.0000, 10, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?)
                """;

        for (int batchStart = 0; batchStart < apps.size(); batchStart += BATCH_SIZE) {
            int chunkSize = Math.min(BATCH_SIZE, apps.size() - batchStart);
            int offset = batchStart;
            jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
                @Override
                public void setValues(PreparedStatement ps, int i) throws SQLException {
                    int seq = startIndex + offset + i + 1;
                    AppCustomerPair app = apps.get(offset + i);
                    AccountProfile profile = profileFor(seq, today);
                    Timestamp createdAt = Timestamp.from(nowTs.toInstant().minusSeconds((long) seq * 15));

                    ps.setString(1, ACCOUNT_PREFIX + seq);
                    ps.setLong(2, app.appId());
                    ps.setLong(3, app.customerId());
                    ps.setLong(4, app.productId());
                    ps.setBigDecimal(5, profile.outstandingPrincipal());
                    ps.setBigDecimal(6, profile.outstandingInterest());
                    ps.setInt(7, profile.dpd());
                    ps.setString(8, profile.classification());
                    ps.setString(9, profile.status());
                    ps.setTimestamp(10, createdAt);
                    ps.setDate(11, Date.valueOf(profile.nextDueDate()));
                    ps.setTimestamp(12, createdAt);
                    ps.setTimestamp(13, nowTs);
                }

                @Override
                public int getBatchSize() {
                    return chunkSize;
                }
            });
        }
    }

    private long insertEmisBatch(
            int startIndex,
            int count,
            int installmentsPerAccount,
            LocalDate today,
            Timestamp nowTs
    ) {
        List<Long> accountIds = jdbcTemplate.query(
                """
                SELECT id
                FROM loan_accounts
                WHERE account_number LIKE 'LN-PERF-%'
                ORDER BY id ASC
                LIMIT ? OFFSET ?
                """,
                ps -> {
                    ps.setInt(1, count);
                    ps.setInt(2, startIndex);
                },
                (rs, rowNum) -> rs.getLong("id")
        );

        String sql = """
                INSERT INTO emi_schedule (
                    loan_account_id, installment_number, due_date,
                    principal_due, interest_due, total_due,
                    principal_paid, interest_paid, status, paid_at, created_at, updated_at
                ) VALUES (?, ?, ?, 1000.00, 100.00, 1100.00, ?, ?, ?, ?, ?, ?)
                """;

        long totalInserted = 0;
        int accountsPerBatch = Math.max(1, BATCH_SIZE / installmentsPerAccount);
        for (int batchStart = 0; batchStart < accountIds.size(); batchStart += accountsPerBatch) {
            int accChunk = Math.min(accountsPerBatch, accountIds.size() - batchStart);
            int totalRows = accChunk * installmentsPerAccount;
            int offset = batchStart;

            jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
                @Override
                public void setValues(PreparedStatement ps, int i) throws SQLException {
                    int accOffset = i / installmentsPerAccount;
                    int instNum = (i % installmentsPerAccount) + 1;
                    int seq = startIndex + offset + accOffset + 1;
                    Long accountId = accountIds.get(offset + accOffset);
                    AccountProfile profile = profileFor(seq, today);

                    LocalDate dueDate = profile.nextDueDate().plusMonths(instNum - 1L);
                    boolean isFirstPastOverdue = profile.dpd() > 0 && instNum == 1;
                    boolean isSecondPastOverdue = profile.dpd() > 30 && instNum == 2;
                    boolean isPaidPast = profile.dpd() == 0 && instNum == 1;

                    String status;
                    BigDecimal pPaid = BigDecimal.ZERO;
                    BigDecimal iPaid = BigDecimal.ZERO;
                    Timestamp paidAt = null;
                    if (isPaidPast) {
                        status = "PAID";
                        pPaid = new BigDecimal("1000.00");
                        iPaid = new BigDecimal("100.00");
                        paidAt = nowTs;
                        dueDate = today.minusDays(5);
                    } else if (isFirstPastOverdue || isSecondPastOverdue) {
                        status = "OVERDUE";
                    } else {
                        status = "PENDING";
                    }

                    ps.setLong(1, accountId);
                    ps.setInt(2, instNum);
                    ps.setDate(3, Date.valueOf(dueDate));
                    ps.setBigDecimal(4, pPaid);
                    ps.setBigDecimal(5, iPaid);
                    ps.setString(6, status);
                    ps.setTimestamp(7, paidAt);
                    ps.setTimestamp(8, nowTs);
                    ps.setTimestamp(9, nowTs);
                }

                @Override
                public int getBatchSize() {
                    return totalRows;
                }
            });
            totalInserted += totalRows;
        }
        return totalInserted;
    }

    private AccountProfile profileFor(int seq, LocalDate today) {
        int bucket = seq % 20;
        if (bucket < 14) { // 70% STANDARD
            return new AccountProfile(0, "STANDARD", "ACTIVE",
                    new BigDecimal("8000.00"), new BigDecimal("800.00"), today.plusDays(15));
        }
        if (bucket < 17) { // 15% SMA_0
            int dpd = (seq % 30) + 1;
            return new AccountProfile(dpd, "SMA_0", "DELINQUENT",
                    new BigDecimal("9000.00"), new BigDecimal("900.00"), today.minusDays(dpd));
        }
        if (bucket == 17) { // 5% SMA_1
            int dpd = 31 + (seq % 30);
            return new AccountProfile(dpd, "SMA_1", "DELINQUENT",
                    new BigDecimal("9500.00"), new BigDecimal("950.00"), today.minusDays(dpd));
        }
        if (bucket == 18) { // 5% SMA_2
            int dpd = 61 + (seq % 30);
            return new AccountProfile(dpd, "SMA_2", "DELINQUENT",
                    new BigDecimal("9800.00"), new BigDecimal("980.00"), today.minusDays(dpd));
        }
        // 5% NPA
        int dpd = 91 + (seq % 90);
        return new AccountProfile(dpd, "NPA", "DELINQUENT",
                new BigDecimal("10000.00"), new BigDecimal("1000.00"), today.minusDays(dpd));
    }

    private record AppCustomerPair(Long appId, Long customerId, Long productId) {
    }

    private record AccountProfile(
            int dpd,
            String classification,
            String status,
            BigDecimal outstandingPrincipal,
            BigDecimal outstandingInterest,
            LocalDate nextDueDate
    ) {
    }

    public record SeedSummary(int accountsCreated, long emisCreated, long elapsedMs) {
    }
}
