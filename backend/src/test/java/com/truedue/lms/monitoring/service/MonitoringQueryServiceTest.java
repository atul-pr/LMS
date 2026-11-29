package com.truedue.lms.monitoring.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.monitoring.domain.OverdueClassification;
import com.truedue.lms.monitoring.dto.BucketMetricResponse;
import com.truedue.lms.monitoring.dto.MonitoringSummaryResponse;
import com.truedue.lms.monitoring.dto.RiskyAccountResponse;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@SpringJUnitConfig(classes = MonitoringQueryServiceTest.Config.class)
class MonitoringQueryServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-11-29T12:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 29);

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MonitoringQueryService monitoringQueryService;

    @BeforeEach
    void seedDataset() {
        jdbcTemplate.execute("DELETE FROM emi_schedule");
        jdbcTemplate.execute("DELETE FROM loan_accounts");

        // 1. STANDARD active account (1050.00 outstanding, 0.00 overdue)
        long acc1 = insertAccount("LN-M-1", 101L, "1000.00", "50.00", 0, "STANDARD", "ACTIVE", TODAY.plusDays(10));
        insertInstallment(acc1, 1, TODAY.plusDays(10), "1050.00", "0.00", "0.00", "PENDING");

        // 2. SMA_0 delinquent account (900.00 outstanding, 300.00 overdue from PARTIAL installment)
        long acc2 = insertAccount("LN-M-2", 102L, "800.00", "100.00", 15, "SMA_0", "DELINQUENT", TODAY.minusDays(15));
        insertInstallment(acc2, 1, TODAY.minusDays(15), "450.00", "100.00", "50.00", "PARTIAL");
        insertInstallment(acc2, 2, TODAY.plusDays(15), "600.00", "0.00", "0.00", "PENDING");

        // 3. SMA_2 delinquent account (1350.00 outstanding, 700.00 overdue across 2 unpaid installments)
        long acc3 = insertAccount("LN-M-3", 103L, "1200.00", "150.00", 75, "SMA_2", "DELINQUENT", TODAY.minusDays(75));
        insertInstallment(acc3, 1, TODAY.minusDays(75), "350.00", "0.00", "0.00", "OVERDUE");
        insertInstallment(acc3, 2, TODAY.minusDays(45), "350.00", "0.00", "0.00", "PENDING");
        insertInstallment(acc3, 3, TODAY.plusDays(15), "650.00", "0.00", "0.00", "PENDING");

        // 4. NPA delinquent account (1700.00 outstanding, 1700.00 overdue)
        long acc4 = insertAccount("LN-M-4", 104L, "1500.00", "200.00", 110, "NPA", "DELINQUENT", TODAY.minusDays(110));
        insertInstallment(acc4, 1, TODAY.minusDays(110), "850.00", "0.00", "0.00", "OVERDUE");
        insertInstallment(acc4, 2, TODAY.minusDays(80), "850.00", "0.00", "0.00", "OVERDUE");

        // 5. CLOSED settled account (must not count toward active portfolio metrics)
        long acc5 = insertAccount("LN-M-5", 105L, "0.00", "0.00", 0, "STANDARD", "CLOSED", null);
        insertInstallment(acc5, 1, TODAY.minusDays(30), "500.00", "450.00", "50.00", "PAID");
    }

    @Test
    void computesExactPortfolioSummaryAndClassBucketsFromSeededData() {
        MonitoringSummaryResponse summary = monitoringQueryService.getSummary();

        assertThat(summary.totalAccounts()).isEqualTo(4L);
        assertThat(summary.totalOutstanding()).isEqualByComparingTo("5000.00");
        assertThat(summary.overdueAmount()).isEqualByComparingTo("2700.00");
        assertThat(summary.npaCount()).isEqualTo(1L);
        assertThat(summary.npaPercentage()).isEqualByComparingTo("25.00");

        List<BucketMetricResponse> buckets = monitoringQueryService.getBuckets();
        assertThat(buckets).hasSize(OverdueClassification.values().length);
        Map<OverdueClassification, BucketMetricResponse> byClass = buckets.stream()
                .collect(Collectors.toMap(BucketMetricResponse::classification, Function.identity()));

        assertThat(byClass.get(OverdueClassification.STANDARD).accountCount()).isEqualTo(1L);
        assertThat(byClass.get(OverdueClassification.STANDARD).outstandingAmount()).isEqualByComparingTo("1050.00");

        assertThat(byClass.get(OverdueClassification.SMA_0).accountCount()).isEqualTo(1L);
        assertThat(byClass.get(OverdueClassification.SMA_0).outstandingAmount()).isEqualByComparingTo("900.00");

        assertThat(byClass.get(OverdueClassification.SMA_1).accountCount()).isEqualTo(0L);
        assertThat(byClass.get(OverdueClassification.SMA_1).outstandingAmount()).isEqualByComparingTo("0.00");

        assertThat(byClass.get(OverdueClassification.SMA_2).accountCount()).isEqualTo(1L);
        assertThat(byClass.get(OverdueClassification.SMA_2).outstandingAmount()).isEqualByComparingTo("1350.00");

        assertThat(byClass.get(OverdueClassification.NPA).accountCount()).isEqualTo(1L);
        assertThat(byClass.get(OverdueClassification.NPA).outstandingAmount()).isEqualByComparingTo("1700.00");
    }

    @Test
    void returnsTopRiskyAccountsOrderedByDpdDescendingWithPagination() {
        PagedResponse<RiskyAccountResponse> page0 = monitoringQueryService.getRiskyAccounts(0, 2, 1);

        assertThat(page0.totalElements()).isEqualTo(3L);
        assertThat(page0.totalPages()).isEqualTo(2);
        assertThat(page0.first()).isTrue();
        assertThat(page0.last()).isFalse();
        assertThat(page0.content()).hasSize(2);
        assertThat(page0.content().get(0).riskRank()).isEqualTo(1L);
        assertThat(page0.content().get(0).accountNumber()).isEqualTo("LN-M-4");
        assertThat(page0.content().get(0).dpd()).isEqualTo(110);
        assertThat(page0.content().get(0).overdueAmount()).isEqualByComparingTo("1700.00");

        assertThat(page0.content().get(1).riskRank()).isEqualTo(2L);
        assertThat(page0.content().get(1).accountNumber()).isEqualTo("LN-M-3");
        assertThat(page0.content().get(1).dpd()).isEqualTo(75);
        assertThat(page0.content().get(1).overdueAmount()).isEqualByComparingTo("700.00");

        PagedResponse<RiskyAccountResponse> page1 = monitoringQueryService.getRiskyAccounts(1, 2, 1);
        assertThat(page1.totalElements()).isEqualTo(3L);
        assertThat(page1.first()).isFalse();
        assertThat(page1.last()).isTrue();
        assertThat(page1.content()).hasSize(1);
        assertThat(page1.content().get(0).riskRank()).isEqualTo(3L);
        assertThat(page1.content().get(0).accountNumber()).isEqualTo("LN-M-2");
        assertThat(page1.content().get(0).overdueAmount()).isEqualByComparingTo("300.00");

        PagedResponse<RiskyAccountResponse> emptyBeyondEnd = monitoringQueryService.getRiskyAccounts(2, 2, 1);
        assertThat(emptyBeyondEnd.content()).isEmpty();
        assertThat(emptyBeyondEnd.totalElements()).isEqualTo(3L);

        assertThatThrownBy(() -> monitoringQueryService.getRiskyAccounts(-1, 10, 1))
                .isInstanceOf(BadRequestException.class);
    }

    private long insertAccount(
            String number,
            long customerId,
            String outstandingPrincipal,
            String outstandingInterest,
            int dpd,
            String classification,
            String status,
            LocalDate nextDueDate
    ) {
        jdbcTemplate.update(
                """
                INSERT INTO loan_accounts (
                    account_number, customer_id, outstanding_principal, outstanding_interest,
                    dpd, classification, status, next_due_date
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                number,
                customerId,
                new BigDecimal(outstandingPrincipal),
                new BigDecimal(outstandingInterest),
                dpd,
                classification,
                status,
                nextDueDate != null ? Date.valueOf(nextDueDate) : null
        );
        Long id = jdbcTemplate.queryForObject(
                "SELECT id FROM loan_accounts WHERE account_number = ?",
                Long.class,
                number
        );
        return id != null ? id : 0L;
    }

    private void insertInstallment(
            long accountId,
            int number,
            LocalDate dueDate,
            String totalDue,
            String principalPaid,
            String interestPaid,
            String status
    ) {
        jdbcTemplate.update(
                """
                INSERT INTO emi_schedule (
                    loan_account_id, installment_number, due_date,
                    total_due, principal_paid, interest_paid, status
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                accountId,
                number,
                Date.valueOf(dueDate),
                new BigDecimal(totalDue),
                new BigDecimal(principalPaid),
                new BigDecimal(interestPaid),
                status
        );
    }

    @Configuration
    @EnableTransactionManagement
    static class Config {

        @Bean(destroyMethod = "close")
        DataSource dataSource() {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl("jdbc:h2:mem:monitoring_query_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
            config.setDriverClassName("org.h2.Driver");
            config.setUsername("sa");
            config.setPassword("");
            DataSource ds = new HikariDataSource(config);

            JdbcTemplate init = new JdbcTemplate(ds);
            init.execute("""
                    CREATE TABLE IF NOT EXISTS loan_accounts (
                        id                    BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                        account_number        VARCHAR(40) NOT NULL UNIQUE,
                        customer_id           BIGINT NOT NULL,
                        outstanding_principal NUMERIC(19, 2) NOT NULL,
                        outstanding_interest  NUMERIC(19, 2) NOT NULL,
                        dpd                   INTEGER NOT NULL DEFAULT 0,
                        classification        VARCHAR(20) NOT NULL DEFAULT 'STANDARD',
                        status                VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
                        next_due_date         DATE
                    )
                    """);
            init.execute("""
                    CREATE TABLE IF NOT EXISTS emi_schedule (
                        id                 BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                        loan_account_id    BIGINT NOT NULL,
                        installment_number INTEGER NOT NULL,
                        due_date           DATE NOT NULL,
                        total_due          NUMERIC(19, 2) NOT NULL,
                        principal_paid     NUMERIC(19, 2) NOT NULL DEFAULT 0.00,
                        interest_paid      NUMERIC(19, 2) NOT NULL DEFAULT 0.00,
                        status             VARCHAR(20) NOT NULL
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
        MonitoringQueryService monitoringQueryService(JdbcTemplate jdbcTemplate, Clock clock) {
            return new MonitoringQueryService(jdbcTemplate, clock);
        }
    }
}
