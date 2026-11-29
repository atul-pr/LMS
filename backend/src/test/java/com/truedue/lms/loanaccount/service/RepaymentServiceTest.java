package com.truedue.lms.loanaccount.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.truedue.lms.audit.service.AuditService;
import com.truedue.lms.common.outbox.OutboxService;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.common.exception.ConflictException;
import com.truedue.lms.common.exception.UnprocessableEntityException;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.ledger.entity.LedgerAccount;
import com.truedue.lms.ledger.entity.LedgerAccountType;
import com.truedue.lms.ledger.entity.LedgerEntryType;
import com.truedue.lms.ledger.repository.LedgerAccountRepository;
import com.truedue.lms.ledger.service.LedgerService;
import com.truedue.lms.ledger.service.LedgerService.Line;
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
import com.truedue.lms.loanaccount.service.RepaymentService.RepaymentResult;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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

@SpringJUnitConfig(classes = RepaymentServiceTest.Config.class)
class RepaymentServiceTest {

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

    @Autowired
    private AuditService auditService;

    private LoanAccount savedAccount;
    private AuthPrincipal staffPrincipal;

    @BeforeEach
    void setUp() {
        idempotencyRecordRepository.deleteAll();
        repaymentRepository.deleteAll();
        emiInstallmentRepository.deleteAll();
        loanAccountRepository.deleteAll();
        ledgerAccountRepository.deleteAll();
        reset(ledgerService, auditService);

        when(ledgerService.postTransaction(anyString(), anyList())).thenReturn(List.of());

        ledgerAccountRepository.saveAll(List.of(
                new LedgerAccount("CASH", "Cash / Bank Account", LedgerAccountType.ASSET, null, FIXED_NOW),
                new LedgerAccount("LOAN_RECEIVABLE", "Loan Principal Receivable", LedgerAccountType.ASSET, null, FIXED_NOW),
                new LedgerAccount("INTEREST_INCOME", "Loan Interest Income", LedgerAccountType.INCOME, null, FIXED_NOW)
        ));

        savedAccount = loanAccountRepository.save(new LoanAccount(
                "LN-TEST0100",
                10L,
                20L,
                30L,
                new BigDecimal("820.00"),
                new BigDecimal("12.0000"),
                2,
                new BigDecimal("180.00"),
                LocalDate.of(2026, 12, 29),
                FIXED_NOW
        ));

        emiInstallmentRepository.saveAll(List.of(
                new EmiInstallment(
                        savedAccount.getId(),
                        1,
                        LocalDate.of(2026, 12, 29),
                        new BigDecimal("400.00"),
                        new BigDecimal("100.00"),
                        new BigDecimal("500.00"),
                        FIXED_NOW
                ),
                new EmiInstallment(
                        savedAccount.getId(),
                        2,
                        LocalDate.of(2027, 1, 29),
                        new BigDecimal("420.00"),
                        new BigDecimal("80.00"),
                        new BigDecimal("500.00"),
                        FIXED_NOW
                )
        ));

        staffPrincipal = new AuthPrincipal(900L, "officer@truedue.test", Set.of(RoleName.LOAN_OFFICER.name()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void allocatesOldestInstallmentInterestBeforePrincipalAndClosesAccountOnFullSettlement() {
        RepaymentResult first = repaymentService.recordRepayment(
                savedAccount.getId(),
                "idem-step-1",
                new CreateRepaymentRequest(new BigDecimal("150.00"), PaymentMethod.UPI),
                staffPrincipal
        );

        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(first.response().interestComponent()).isEqualByComparingTo("100.00");
        assertThat(first.response().principalComponent()).isEqualByComparingTo("50.00");
        assertThat(first.response().outstandingInterest()).isEqualByComparingTo("80.00");
        assertThat(first.response().outstandingPrincipal()).isEqualByComparingTo("770.00");
        assertThat(first.response().accountStatus()).isEqualTo(LoanAccountStatus.ACTIVE);

        List<EmiInstallment> afterFirst = emiInstallmentRepository
                .findByLoanAccountIdOrderByInstallmentNumberAsc(savedAccount.getId());
        assertThat(afterFirst.get(0).getStatus()).isEqualTo(EmiInstallmentStatus.PARTIAL);
        assertThat(afterFirst.get(0).getInterestPaid()).isEqualByComparingTo("100.00");
        assertThat(afterFirst.get(0).getPrincipalPaid()).isEqualByComparingTo("50.00");
        assertThat(afterFirst.get(1).getStatus()).isEqualTo(EmiInstallmentStatus.PENDING);

        RepaymentResult second = repaymentService.recordRepayment(
                savedAccount.getId(),
                "idem-step-2",
                new CreateRepaymentRequest(new BigDecimal("430.00"), PaymentMethod.BANK_TRANSFER),
                staffPrincipal
        );

        assertThat(second.response().interestComponent()).isEqualByComparingTo("80.00");
        assertThat(second.response().principalComponent()).isEqualByComparingTo("350.00");
        assertThat(second.response().outstandingInterest()).isEqualByComparingTo("0.00");
        assertThat(second.response().outstandingPrincipal()).isEqualByComparingTo("420.00");

        List<EmiInstallment> afterSecond = emiInstallmentRepository
                .findByLoanAccountIdOrderByInstallmentNumberAsc(savedAccount.getId());
        assertThat(afterSecond.get(0).getStatus()).isEqualTo(EmiInstallmentStatus.PAID);
        assertThat(afterSecond.get(1).getStatus()).isEqualTo(EmiInstallmentStatus.PARTIAL);
        assertThat(afterSecond.get(1).getInterestPaid()).isEqualByComparingTo("80.00");
        assertThat(afterSecond.get(1).getPrincipalPaid()).isEqualByComparingTo("0.00");

        RepaymentResult third = repaymentService.recordRepayment(
                savedAccount.getId(),
                "idem-step-3",
                new CreateRepaymentRequest(new BigDecimal("420.00"), PaymentMethod.ACH),
                staffPrincipal
        );

        assertThat(third.response().interestComponent()).isEqualByComparingTo("0.00");
        assertThat(third.response().principalComponent()).isEqualByComparingTo("420.00");
        assertThat(third.response().accountStatus()).isEqualTo(LoanAccountStatus.CLOSED);

        LoanAccount closedAccount = loanAccountRepository.findById(savedAccount.getId()).orElseThrow();
        assertThat(closedAccount.getStatus()).isEqualTo(LoanAccountStatus.CLOSED);
        assertThat(closedAccount.getClosedAt()).isEqualTo(FIXED_NOW);
        assertThat(closedAccount.getNextDueDate()).isNull();

        ArgumentCaptor<List<Line>> linesCaptor = ArgumentCaptor.forClass(List.class);
        verify(ledgerService, times(3)).postTransaction(anyString(), linesCaptor.capture());
        List<Line> finalLines = linesCaptor.getAllValues().get(2);
        assertThat(finalLines).hasSize(2);
        assertThat(finalLines.get(0).entryType()).isEqualTo(LedgerEntryType.DEBIT);
        assertThat(finalLines.get(0).amount()).isEqualByComparingTo("420.00");
        assertThat(finalLines.get(1).entryType()).isEqualTo(LedgerEntryType.CREDIT);
        assertThat(finalLines.get(1).account().getCode()).isEqualTo("LOAN_RECEIVABLE");
        assertThat(finalLines.get(1).amount()).isEqualByComparingTo("420.00");

        verify(auditService, times(3)).record(
                eq("LOAN_ACCOUNT"),
                eq(savedAccount.getId()),
                eq("REPAYMENT_POSTED"),
                any(),
                any()
        );
    }

    @Test
    void retryWithSameKeyAndSameBodyReturnsOriginalResponseWithoutPostingAgain() {
        CreateRepaymentRequest request = new CreateRepaymentRequest(new BigDecimal("250.00"), PaymentMethod.CARD);

        RepaymentResult original = repaymentService.recordRepayment(
                savedAccount.getId(),
                "idem-retry-1",
                request,
                staffPrincipal
        );
        reset(ledgerService, auditService);

        RepaymentResult replay = repaymentService.recordRepayment(
                savedAccount.getId(),
                "idem-retry-1",
                new CreateRepaymentRequest(new BigDecimal("250.00"), PaymentMethod.CARD),
                staffPrincipal
        );

        assertThat(replay).isEqualTo(original);
        assertThat(repaymentRepository.findByLoanAccountIdOrderByIdAsc(savedAccount.getId())).hasSize(1);
        LoanAccount accountAfterReplay = loanAccountRepository.findById(savedAccount.getId()).orElseThrow();
        assertThat(accountAfterReplay.getOutstandingPrincipal()).isEqualByComparingTo("670.00");
        assertThat(accountAfterReplay.getOutstandingInterest()).isEqualByComparingTo("80.00");
        verifyNoInteractions(ledgerService, auditService);
    }

    @Test
    void sameIdempotencyKeyWithDifferentBodyThrows422AndPostsNothing() {
        repaymentService.recordRepayment(
                savedAccount.getId(),
                "idem-conflict-1",
                new CreateRepaymentRequest(new BigDecimal("100.00"), PaymentMethod.MANUAL),
                staffPrincipal
        );
        reset(ledgerService, auditService);

        assertThatThrownBy(() -> repaymentService.recordRepayment(
                savedAccount.getId(),
                "idem-conflict-1",
                new CreateRepaymentRequest(new BigDecimal("150.00"), PaymentMethod.MANUAL),
                staffPrincipal
        ))
                .isInstanceOf(UnprocessableEntityException.class)
                .hasMessageContaining("different request payload");

        assertThat(repaymentRepository.findByLoanAccountIdOrderByIdAsc(savedAccount.getId())).hasSize(1);
        verifyNoInteractions(ledgerService, auditService);
    }

    @Test
    void rejectsOverpaymentAndPaymentsOnClosedAccounts() {
        assertThatThrownBy(() -> repaymentService.recordRepayment(
                savedAccount.getId(),
                "idem-overpay-1",
                new CreateRepaymentRequest(new BigDecimal("1000.01"), PaymentMethod.MANUAL),
                staffPrincipal
        ))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("exceeds outstanding balance");

        repaymentService.recordRepayment(
                savedAccount.getId(),
                "idem-full-close",
                new CreateRepaymentRequest(new BigDecimal("1000.00"), PaymentMethod.BANK_TRANSFER),
                staffPrincipal
        );

        assertThatThrownBy(() -> repaymentService.recordRepayment(
                savedAccount.getId(),
                "idem-after-close",
                new CreateRepaymentRequest(new BigDecimal("10.00"), PaymentMethod.BANK_TRANSFER),
                staffPrincipal
        ))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("CLOSED");
    }

    @Test
    void ledgerFailureRollsBackRepaymentScheduleAndIdempotencyRecord() {
        doThrow(new IllegalStateException("Ledger down"))
                .when(ledgerService).postTransaction(anyString(), anyList());

        assertThatThrownBy(() -> repaymentService.recordRepayment(
                savedAccount.getId(),
                "idem-rollback-1",
                new CreateRepaymentRequest(new BigDecimal("200.00"), PaymentMethod.MANUAL),
                staffPrincipal
        )).isInstanceOf(IllegalStateException.class);

        assertThat(repaymentRepository.findAll()).isEmpty();
        assertThat(idempotencyRecordRepository.findAll()).isEmpty();
        LoanAccount untouched = loanAccountRepository.findById(savedAccount.getId()).orElseThrow();
        assertThat(untouched.getOutstandingPrincipal()).isEqualByComparingTo("820.00");
        assertThat(untouched.getOutstandingInterest()).isEqualByComparingTo("180.00");
        List<EmiInstallment> untouchedSchedule = emiInstallmentRepository
                .findByLoanAccountIdOrderByInstallmentNumberAsc(savedAccount.getId());
        assertThat(untouchedSchedule).allSatisfy(item ->
                assertThat(item.getStatus()).isEqualTo(EmiInstallmentStatus.PENDING));
    }

    @Configuration
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = {LoanAccountRepository.class, LedgerAccountRepository.class})
    static class Config {

        @Bean(destroyMethod = "close")
        DataSource dataSource() {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl("jdbc:h2:mem:repayment_service_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
            config.setDriverClassName("org.h2.Driver");
            config.setUsername("sa");
            config.setPassword("");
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
