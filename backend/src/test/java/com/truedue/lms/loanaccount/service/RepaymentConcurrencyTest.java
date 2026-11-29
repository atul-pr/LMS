package com.truedue.lms.loanaccount.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.truedue.lms.audit.service.AuditService;
import com.truedue.lms.common.outbox.OutboxService;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.ledger.entity.LedgerAccount;
import com.truedue.lms.ledger.entity.LedgerAccountType;
import com.truedue.lms.ledger.repository.LedgerAccountRepository;
import com.truedue.lms.ledger.service.LedgerService;
import com.truedue.lms.loanaccount.dto.CreateRepaymentRequest;
import com.truedue.lms.loanaccount.entity.EmiInstallment;
import com.truedue.lms.loanaccount.entity.EmiInstallmentStatus;
import com.truedue.lms.loanaccount.entity.LoanAccount;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.loanaccount.entity.PaymentMethod;
import com.truedue.lms.loanaccount.entity.Repayment;
import com.truedue.lms.loanaccount.repository.EmiInstallmentRepository;
import com.truedue.lms.loanaccount.repository.IdempotencyRecordRepository;
import com.truedue.lms.loanaccount.repository.LoanAccountRepository;
import com.truedue.lms.loanaccount.repository.RepaymentRepository;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@SpringJUnitConfig(classes = RepaymentConcurrencyTest.Config.class)
class RepaymentConcurrencyTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-11-29T12:00:00Z");

    @Autowired
    private RepaymentService repaymentService;

    @Autowired
    private LoanAccountRepository loanAccountRepository;

    @Autowired
    private EmiInstallmentRepository emiInstallmentRepository;

    @Autowired
    private RepaymentRepository repaymentRepository;

    @Autowired
    private IdempotencyRecordRepository idempotencyRecordRepository;

    @Autowired
    private LedgerAccountRepository ledgerAccountRepository;

    @Autowired
    private LedgerService ledgerService;

    @BeforeEach
    void setUp() {
        idempotencyRecordRepository.deleteAll();
        repaymentRepository.deleteAll();
        emiInstallmentRepository.deleteAll();
        loanAccountRepository.deleteAll();
        ledgerAccountRepository.deleteAll();

        when(ledgerService.postTransaction(anyString(), anyList())).thenReturn(List.of());

        ledgerAccountRepository.saveAll(List.of(
                new LedgerAccount("CASH", "Cash / Bank Account", LedgerAccountType.ASSET, null, FIXED_NOW),
                new LedgerAccount("LOAN_RECEIVABLE", "Loan Principal Receivable", LedgerAccountType.ASSET, null, FIXED_NOW),
                new LedgerAccount("INTEREST_INCOME", "Loan Interest Income", LedgerAccountType.INCOME, null, FIXED_NOW)
        ));
    }

    @Test
    void twentyParallelRepaymentsOnOneAccountSerializeCleanlyAndEndWithExactBalance() throws Exception {
        // 10 installments * (200.00 principal + 50.00 interest) = 2500.00 total balance
        LoanAccount account = loanAccountRepository.save(new LoanAccount(
                "LN-CONC-0001",
                501L,
                601L,
                701L,
                new BigDecimal("2000.00"),
                new BigDecimal("12.0000"),
                10,
                new BigDecimal("500.00"),
                LocalDate.of(2026, 12, 29),
                FIXED_NOW
        ));

        List<EmiInstallment> installments = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            installments.add(new EmiInstallment(
                    account.getId(),
                    i,
                    LocalDate.of(2026, 11, 29).plusMonths(i),
                    new BigDecimal("200.00"),
                    new BigDecimal("50.00"),
                    new BigDecimal("250.00"),
                    FIXED_NOW
            ));
        }
        emiInstallmentRepository.saveAll(installments);

        AuthPrincipal officer = new AuthPrincipal(800L, "officer@truedue.test", Set.of(RoleName.LOAN_OFFICER.name()));
        int workers = 20;
        ExecutorService executor = Executors.newFixedThreadPool(workers);
        CountDownLatch ready = new CountDownLatch(workers);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < workers; i++) {
                final String key = "parallel-pay-" + i;
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Start latch timed out");
                    }
                    return repaymentService.recordRepayment(
                            account.getId(),
                            key,
                            new CreateRepaymentRequest(new BigDecimal("100.00"), PaymentMethod.ACH),
                            officer
                    );
                }));
            }

            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            for (Future<?> future : futures) {
                future.get(15, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        // 20 * 100.00 = 2000.00 paid against 2500.00 (8 installments * 250.00 = 2000.00) -> 500.00 remains
        LoanAccount finalAccount = loanAccountRepository.findById(account.getId()).orElseThrow();
        assertThat(finalAccount.getOutstandingPrincipal()).isEqualByComparingTo("400.00");
        assertThat(finalAccount.getOutstandingInterest()).isEqualByComparingTo("100.00");
        assertThat(finalAccount.getStatus()).isEqualTo(LoanAccountStatus.ACTIVE);

        List<Repayment> savedRepayments = repaymentRepository.findByLoanAccountIdOrderByIdAsc(account.getId());
        assertThat(savedRepayments).hasSize(20);
        BigDecimal totalPaid = savedRepayments.stream()
                .map(Repayment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal principalPaid = savedRepayments.stream()
                .map(Repayment::getPrincipalComponent)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal interestPaid = savedRepayments.stream()
                .map(Repayment::getInterestComponent)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        assertThat(totalPaid).isEqualByComparingTo("2000.00");
        assertThat(principalPaid).isEqualByComparingTo("1600.00");
        assertThat(interestPaid).isEqualByComparingTo("400.00");

        List<EmiInstallment> updatedSchedule = emiInstallmentRepository
                .findByLoanAccountIdOrderByInstallmentNumberAsc(account.getId());
        assertThat(updatedSchedule.subList(0, 8))
                .allSatisfy(item -> assertThat(item.getStatus()).isEqualTo(EmiInstallmentStatus.PAID));
        assertThat(updatedSchedule.subList(8, 10))
                .allSatisfy(item -> assertThat(item.getStatus()).isEqualTo(EmiInstallmentStatus.PENDING));
    }

    @Configuration
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = {LoanAccountRepository.class, LedgerAccountRepository.class})
    static class Config {

        @Bean(destroyMethod = "close")
        DataSource dataSource() {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl("jdbc:h2:mem:repayment_concurrency_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000");
            config.setDriverClassName("org.h2.Driver");
            config.setUsername("sa");
            config.setPassword("");
            config.setMaximumPoolSize(25);
            return new HikariDataSource(config);
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
            HibernateJpaVendorAdapter vendorAdapter = new HibernateJpaVendorAdapter();
            vendorAdapter.setGenerateDdl(true);
            Properties props = new Properties();
            props.setProperty("hibernate.hbm2ddl.auto", "create-drop");
            props.setProperty("hibernate.dialect", "org.hibernate.dialect.H2Dialect");

            LocalContainerEntityManagerFactoryBean emf = new LocalContainerEntityManagerFactoryBean();
            emf.setDataSource(dataSource);
            emf.setPackagesToScan(
                    LoanAccount.class.getPackageName(),
                    LedgerAccount.class.getPackageName()
            );
            emf.setJpaVendorAdapter(vendorAdapter);
            emf.setJpaProperties(props);
            return emf;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory emf) {
            return new JpaTransactionManager(emf);
        }

        @Bean
        Clock clock() {
            return Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper().registerModule(new JavaTimeModule());
        }

        @Bean
        CustomerQueryService customerQueryService() {
            return mock(CustomerQueryService.class);
        }

        @Bean
        LedgerService ledgerService() {
            return mock(LedgerService.class);
        }

        @Bean
        AuditService auditService() {
            return mock(AuditService.class);
        }

        @Bean
        OutboxService outboxService() {
            return mock(OutboxService.class);
        }

        @Bean
        RepaymentService repaymentService(
                LoanAccountRepository loanAccountRepository,
                EmiInstallmentRepository emiInstallmentRepository,
                RepaymentRepository repaymentRepository,
                IdempotencyRecordRepository idempotencyRecordRepository,
                CustomerQueryService customerQueryService,
                LedgerAccountRepository ledgerAccountRepository,
                LedgerService ledgerService,
                AuditService auditService,
                OutboxService outboxService,
                ObjectMapper objectMapper,
                Clock clock
        ) {
            return new RepaymentService(
                    loanAccountRepository,
                    emiInstallmentRepository,
                    repaymentRepository,
                    idempotencyRecordRepository,
                    customerQueryService,
                    ledgerAccountRepository,
                    ledgerService,
                    auditService,
                    outboxService,
                    objectMapper,
                    clock
            );
        }
    }
}
