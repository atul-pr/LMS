package com.truedue.lms.monitoring.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.truedue.lms.audit.service.AuditService;
import com.truedue.lms.common.outbox.OutboxService;
import com.truedue.lms.ledger.entity.LedgerAccount;
import com.truedue.lms.ledger.entity.LedgerAccountType;
import com.truedue.lms.ledger.repository.LedgerAccountRepository;
import com.truedue.lms.ledger.repository.LedgerEntryRepository;
import com.truedue.lms.ledger.service.DoubleEntryLedgerService;
import com.truedue.lms.ledger.service.LedgerService;
import com.truedue.lms.monitoring.config.MonitoringProperties;
import com.truedue.lms.monitoring.config.SchedulingConfig;
import com.truedue.lms.monitoring.domain.OverdueClassification;
import com.truedue.lms.monitoring.job.OverdueClassificationJob;
import com.truedue.lms.monitoring.service.OverdueClassificationService.ClassificationRunSummary;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@SpringJUnitConfig(classes = {OverdueClassificationServiceTest.Config.class, SchedulingConfig.class})
@TestPropertySource(properties = {
        "truedue.monitoring.classification-cron=-",
        "truedue.monitoring.chunk-size=1000",
        "truedue.monitoring.lock-at-most-for=PT5M",
        "truedue.monitoring.lock-at-least-for=PT10S",
        "truedue.monitoring.penalty-annual-rate-percent=18.0000"
})
class OverdueClassificationServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-11-29T00:30:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 29);

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private OverdueClassificationService overdueClassificationService;

    @Autowired
    private OverdueClassificationJob overdueClassificationJob;

    @Autowired
    private AuditService auditService;

    @Autowired
    private LedgerService ledgerService;

    @BeforeEach
    void cleanDatabase() {
        reset(auditService, ledgerService);
        jdbcTemplate.execute("DELETE FROM shedlock");
        jdbcTemplate.execute("DELETE FROM loan_classification_history");
        jdbcTemplate.execute("DELETE FROM emi_schedule");
        jdbcTemplate.execute("DELETE FROM loan_accounts");
    }

    @Test
    void computesDpdFromOldestUnpaidInstallmentRecordsHistoryAndAuditsNpaTransitions() {
        long npaAccountId = insertLoanAccount("LN-NPA-1", 0, "ACTIVE", "STANDARD");
        insertInstallment(npaAccountId, 1, TODAY.minusDays(120), "PAID");
        insertInstallment(npaAccountId, 2, TODAY.minusDays(91), "PENDING");

        long sma0AccountId = insertLoanAccount("LN-SMA0-1", 0, "ACTIVE", "STANDARD");
        insertInstallment(sma0AccountId, 1, TODAY.minusDays(30), "PARTIAL");

        long currentAccountId = insertLoanAccount("LN-STD-1", 0, "ACTIVE", "STANDARD");
        insertInstallment(currentAccountId, 1, TODAY.plusDays(15), "PENDING");

        long closedAccountId = insertLoanAccount("LN-CLOSED-1", 0, "CLOSED", "STANDARD");
        insertInstallment(closedAccountId, 1, TODAY.minusDays(120), "PENDING");

        ClassificationRunSummary summary = overdueClassificationService.classifyActiveAccounts();

        assertThat(summary.chunksProcessed()).isEqualTo(1);
        assertThat(summary.accountsScanned()).isEqualTo(3);
        assertThat(summary.accountsUpdated()).isEqualTo(2);
        assertThat(summary.historyRecorded()).isEqualTo(2);
        assertThat(summary.npaAudited()).isEqualTo(1);

        Map<String, Object> npaRow = jdbcTemplate.queryForMap(
                "SELECT dpd, status, classification FROM loan_accounts WHERE id = ?",
                npaAccountId
        );
        assertThat(npaRow.get("dpd")).isEqualTo(91);
        assertThat(npaRow.get("status")).isEqualTo("DELINQUENT");
        assertThat(npaRow.get("classification")).isEqualTo(OverdueClassification.NPA.name());

        Map<String, Object> sma0Row = jdbcTemplate.queryForMap(
                "SELECT dpd, status, classification FROM loan_accounts WHERE id = ?",
                sma0AccountId
        );
        assertThat(sma0Row.get("dpd")).isEqualTo(30);
        assertThat(sma0Row.get("status")).isEqualTo("DELINQUENT");
        assertThat(sma0Row.get("classification")).isEqualTo(OverdueClassification.SMA_0.name());

        List<Map<String, Object>> historyRows = jdbcTemplate.queryForList(
                "SELECT loan_account_id, old_classification, new_classification, dpd "
                        + "FROM loan_classification_history ORDER BY loan_account_id ASC"
        );
        assertThat(historyRows).hasSize(2);

        verify(auditService, times(1)).record(
                eq("LOAN_ACCOUNT"),
                eq(npaAccountId),
                eq("CLASSIFIED_NPA"),
                any(),
                any()
        );
    }

    @Test
    void processesOverTwoThousandAccountsInChunksOfOneThousand() {
        final int totalAccounts = 2500;
        jdbcTemplate.batchUpdate(
                "INSERT INTO loan_accounts (account_number, dpd, status, classification) VALUES (?, 0, 'ACTIVE', 'STANDARD')",
                new BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(PreparedStatement ps, int i) throws SQLException {
                        ps.setString(1, "LN-CHUNK-" + i);
                    }

                    @Override
                    public int getBatchSize() {
                        return totalAccounts;
                    }
                }
        );

        List<Long> accountIds = jdbcTemplate.queryForList(
                "SELECT id FROM loan_accounts ORDER BY id ASC",
                Long.class
        );
        assertThat(accountIds).hasSize(totalAccounts);

        jdbcTemplate.batchUpdate(
                "INSERT INTO emi_schedule (loan_account_id, installment_number, due_date, status) VALUES (?, 1, ?, 'PENDING')",
                new BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(PreparedStatement ps, int i) throws SQLException {
                        ps.setLong(1, accountIds.get(i));
                        LocalDate dueDate;
                        if (i < 1000) {
                            dueDate = TODAY.plusDays(10); // DPD 0 -> STANDARD
                        } else if (i < 2000) {
                            dueDate = TODAY.minusDays(45); // DPD 45 -> SMA_1
                        } else {
                            dueDate = TODAY.minusDays(95); // DPD 95 -> NPA
                        }
                        ps.setDate(2, Date.valueOf(dueDate));
                    }

                    @Override
                    public int getBatchSize() {
                        return totalAccounts;
                    }
                }
        );

        ClassificationRunSummary summary = overdueClassificationService.classifyActiveAccounts();

        assertThat(summary.chunksProcessed()).isEqualTo(3);
        assertThat(summary.accountsScanned()).isEqualTo(2500);
        assertThat(summary.accountsUpdated()).isEqualTo(1500);
        assertThat(summary.historyRecorded()).isEqualTo(1500);
        assertThat(summary.npaAudited()).isEqualTo(500);

        Integer historyCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM loan_classification_history",
                Integer.class
        );
        assertThat(historyCount).isEqualTo(1500);
        verify(auditService, times(500)).record(
                eq("LOAN_ACCOUNT"),
                any(),
                eq("CLASSIFIED_NPA"),
                any(),
                any()
        );
    }

    @Test
    void shedLockPreventsDuplicateExecutionAcrossConcurrentRuns() {
        long accountId = insertLoanAccount("LN-LOCK-1", 0, "ACTIVE", "STANDARD");
        insertInstallment(accountId, 1, TODAY.minusDays(91), "PENDING");

        overdueClassificationJob.runNightlyClassification();

        // Within lockAtLeastFor (PT10S), a second trigger by another instance must not acquire the lock.
        insertInstallment(accountId, 2, TODAY.minusDays(120), "PENDING");
        overdueClassificationJob.runNightlyClassification();

        Integer lockRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM shedlock WHERE name = 'overdueClassificationJob'",
                Integer.class
        );
        assertThat(lockRows).isEqualTo(1);
        verify(auditService, times(1)).record(
                eq("LOAN_ACCOUNT"),
                eq(accountId),
                eq("CLASSIFIED_NPA"),
                any(),
                any()
        );
    }

    @Test
    void accruesDailyPenaltyOncePerDayAndPostsBalancedLedgerLines() {
        long overdueId = insertLoanAccount("LN-PEN-1", 5, "DELINQUENT", "SMA_0");
        jdbcTemplate.update(
                "INSERT INTO emi_schedule (loan_account_id, installment_number, due_date, total_due, principal_paid, interest_paid, status) "
                        + "VALUES (?, 1, ?, 10000.00, 0.00, 0.00, 'PENDING')",
                overdueId, Date.valueOf(TODAY.minusDays(5))
        );

        ClassificationRunSummary firstRun = overdueClassificationService.classifyActiveAccounts();
        assertThat(firstRun.penaltiesAccrued()).isEqualTo(1);

        // 10000 * 18% / 365 = 4.93
        BigDecimal accrued = jdbcTemplate.queryForObject(
                "SELECT accrued_penalty FROM loan_accounts WHERE id = ?",
                BigDecimal.class,
                overdueId
        );
        assertThat(accrued).isEqualByComparingTo("4.93");

        verify(ledgerService, times(1)).postTransaction(
                eq("PENALTY-LN-PEN-1-" + TODAY),
                eq(List.of(
                        new LedgerService.Line(
                                Config.PENALTY_RECEIVABLE,
                                LedgerAccountType.ASSET == LedgerAccountType.ASSET
                                        ? com.truedue.lms.ledger.entity.LedgerEntryType.DEBIT
                                        : null,
                                new BigDecimal("4.93")
                        ),
                        new LedgerService.Line(
                                Config.PENALTY_INCOME,
                                com.truedue.lms.ledger.entity.LedgerEntryType.CREDIT,
                                new BigDecimal("4.93")
                        )
                ))
        );

        // Second run on the same calendar day must not double-accrue penalty
        ClassificationRunSummary secondRun = overdueClassificationService.classifyActiveAccounts();
        assertThat(secondRun.penaltiesAccrued()).isZero();
        BigDecimal afterSecondRun = jdbcTemplate.queryForObject(
                "SELECT accrued_penalty FROM loan_accounts WHERE id = ?",
                BigDecimal.class,
                overdueId
        );
        assertThat(afterSecondRun).isEqualByComparingTo("4.93");
    }

    private long insertLoanAccount(String number, int dpd, String status, String classification) {
        jdbcTemplate.update(
                "INSERT INTO loan_accounts (account_number, dpd, status, classification) VALUES (?, ?, ?, ?)",
                number, dpd, status, classification
        );
        Long id = jdbcTemplate.queryForObject(
                "SELECT id FROM loan_accounts WHERE account_number = ?",
                Long.class,
                number
        );
        return id != null ? id : 0L;
    }

    private void insertInstallment(long accountId, int number, LocalDate dueDate, String status) {
        jdbcTemplate.update(
                "INSERT INTO emi_schedule (loan_account_id, installment_number, due_date, status) VALUES (?, ?, ?, ?)",
                accountId, number, Date.valueOf(dueDate), status
        );
    }

    @Configuration
    @EnableTransactionManagement
    @EnableConfigurationProperties(MonitoringProperties.class)
    static class Config {

        @Bean(destroyMethod = "close")
        DataSource dataSource() {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl("jdbc:h2:mem:monitoring_classification_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
            config.setDriverClassName("org.h2.Driver");
            config.setUsername("sa");
            config.setPassword("");
            DataSource ds = new HikariDataSource(config);

            JdbcTemplate init = new JdbcTemplate(ds);
            init.execute("""
                    CREATE TABLE IF NOT EXISTS shedlock (
                        name       VARCHAR(64)  PRIMARY KEY,
                        lock_until TIMESTAMP WITH TIME ZONE NOT NULL,
                        locked_at  TIMESTAMP WITH TIME ZONE NOT NULL,
                        locked_by  VARCHAR(255) NOT NULL
                    )
                    """);
            init.execute("""
                    CREATE TABLE IF NOT EXISTS loan_accounts (
                        id                        BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                        account_number            VARCHAR(40) NOT NULL UNIQUE,
                        dpd                       INTEGER NOT NULL DEFAULT 0,
                        status                    VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
                        classification            VARCHAR(20) NOT NULL DEFAULT 'STANDARD',
                        accrued_penalty           DECIMAL(19, 2) NOT NULL DEFAULT 0.00,
                        last_penalty_accrued_date DATE,
                        updated_at                TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
                    )
                    """);
            init.execute("""
                    CREATE TABLE IF NOT EXISTS emi_schedule (
                        id                 BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                        loan_account_id    BIGINT NOT NULL,
                        installment_number INTEGER NOT NULL,
                        due_date           DATE NOT NULL,
                        total_due          DECIMAL(19, 2) NOT NULL DEFAULT 0.00,
                        principal_paid     DECIMAL(19, 2) NOT NULL DEFAULT 0.00,
                        interest_paid      DECIMAL(19, 2) NOT NULL DEFAULT 0.00,
                        status             VARCHAR(20) NOT NULL
                    )
                    """);
            init.execute("""
                    CREATE TABLE IF NOT EXISTS loan_classification_history (
                        id                 BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                        loan_account_id    BIGINT NOT NULL,
                        old_classification VARCHAR(20) NOT NULL,
                        new_classification VARCHAR(20) NOT NULL,
                        dpd                INTEGER NOT NULL,
                        classified_date    DATE NOT NULL,
                        created_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
                    )
                    """);
            return ds;
        }

        @Bean
        JdbcTemplate jdbcTemplate(DataSource dataSource) {
            return new JdbcTemplate(dataSource);
        }

        @Bean
        PlatformTransactionManager transactionManager(DataSource dataSource) {
            return new JdbcTransactionManager(dataSource);
        }

        @Bean
        Clock clock() {
            return Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        }

        @Bean
        AuditService auditService() {
            return mock(AuditService.class);
        }

        @Bean
        OutboxService outboxService() {
            return mock(OutboxService.class);
        }

        static final LedgerAccount PENALTY_RECEIVABLE = buildLedgerAccount(10L, "PENALTY_RECEIVABLE", LedgerAccountType.ASSET);
        static final LedgerAccount PENALTY_INCOME = buildLedgerAccount(11L, "PENALTY_INCOME", LedgerAccountType.INCOME);

        private static LedgerAccount buildLedgerAccount(Long id, String code, LedgerAccountType type) {
            LedgerAccount account = new LedgerAccount(code, code, type, null, FIXED_NOW);
            ReflectionTestUtils.setField(account, "id", id);
            return account;
        }

        @Bean
        LedgerAccountRepository ledgerAccountRepository() {
            LedgerAccountRepository repo = mock(LedgerAccountRepository.class);
            when(repo.findByCode("PENALTY_RECEIVABLE")).thenReturn(Optional.of(PENALTY_RECEIVABLE));
            when(repo.findByCode("PENALTY_INCOME")).thenReturn(Optional.of(PENALTY_INCOME));
            return repo;
        }

        @Bean
        LedgerService ledgerService() {
            return mock(LedgerService.class);
        }

        @Bean
        OverdueClassificationService overdueClassificationService(
                JdbcTemplate jdbcTemplate,
                PlatformTransactionManager transactionManager,
                AuditService auditService,
                OutboxService outboxService,
                MonitoringProperties monitoringProperties,
                LedgerAccountRepository ledgerAccountRepository,
                LedgerService ledgerService,
                Clock clock
        ) {
            return new OverdueClassificationService(
                    jdbcTemplate,
                    transactionManager,
                    auditService,
                    outboxService,
                    monitoringProperties,
                    ledgerAccountRepository,
                    ledgerService,
                    clock
            );
        }

        @Bean
        OverdueClassificationJob overdueClassificationJob(
                OverdueClassificationService overdueClassificationService
        ) {
            return new OverdueClassificationJob(overdueClassificationService);
        }
    }
}
