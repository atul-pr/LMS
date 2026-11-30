package com.truedue.lms.loanaccount.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.truedue.lms.audit.entity.AuditLog;
import com.truedue.lms.audit.repository.AuditLogRepository;
import com.truedue.lms.audit.service.AuditService;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.common.exception.ConflictException;
import com.truedue.lms.common.outbox.OutboxService;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.ledger.entity.LedgerAccount;
import com.truedue.lms.ledger.entity.LedgerAccountType;
import com.truedue.lms.ledger.entity.LedgerEntry;
import com.truedue.lms.ledger.entity.LedgerEntryType;
import com.truedue.lms.ledger.repository.LedgerAccountRepository;
import com.truedue.lms.ledger.repository.LedgerEntryRepository;
import com.truedue.lms.ledger.service.DoubleEntryLedgerService;
import com.truedue.lms.ledger.service.LedgerService;
import com.truedue.lms.loanaccount.dto.CreateRepaymentRequest;
import com.truedue.lms.loanaccount.dto.ForeclosureQuoteResponse;
import com.truedue.lms.loanaccount.dto.LoanAccountResponse;
import com.truedue.lms.loanaccount.emi.EmiCalculator;
import com.truedue.lms.loanaccount.emi.EmiScheduleRow;
import com.truedue.lms.loanaccount.emi.ReducingBalanceEmiCalculator;
import com.truedue.lms.loanaccount.emi.ReducingBalanceScheduleGenerator;
import com.truedue.lms.loanaccount.emi.ScheduleGenerator;
import com.truedue.lms.loanaccount.entity.EmiInstallment;
import com.truedue.lms.loanaccount.entity.EmiInstallmentStatus;
import com.truedue.lms.loanaccount.entity.LoanAccount;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.loanaccount.entity.PaymentMethod;
import com.truedue.lms.loanaccount.entity.RepaymentMode;
import com.truedue.lms.loanaccount.repository.EmiInstallmentRepository;
import com.truedue.lms.loanaccount.repository.IdempotencyRecordRepository;
import com.truedue.lms.loanaccount.repository.LoanAccountRepository;
import com.truedue.lms.loanaccount.repository.RepaymentRepository;
import com.truedue.lms.loanaccount.service.RepaymentService.RepaymentResult;
import com.truedue.lms.monitoring.domain.OverdueClassification;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@SpringJUnitConfig(classes = ServicingExpansionUnitTest.Config.class)
class ServicingExpansionUnitTest {

    private static final Instant DISBURSED_AT = Instant.parse("2026-11-14T12:00:00Z");
    private static final Instant FIXED_NOW = Instant.parse("2026-11-29T12:00:00Z");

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
    private LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private LoanAccountService loanAccountService;

    @Autowired
    private RepaymentService repaymentService;

    @Autowired
    private LoanAccountWriteOffService writeOffService;

    @Autowired
    private ScheduleGenerator scheduleGenerator;

    private AuthPrincipal adminPrincipal;

    @BeforeEach
    void clean() {
        ledgerEntryRepository.deleteAll();
        idempotencyRecordRepository.deleteAll();
        repaymentRepository.deleteAll();
        emiInstallmentRepository.deleteAll();
        loanAccountRepository.deleteAll();
        ledgerAccountRepository.deleteAll();
        auditLogRepository.deleteAll();

        ledgerAccountRepository.saveAll(List.of(
                new LedgerAccount("CASH", "Cash", LedgerAccountType.ASSET, null, FIXED_NOW),
                new LedgerAccount("LOAN_RECEIVABLE", "Loans Receivable", LedgerAccountType.ASSET, null, FIXED_NOW),
                new LedgerAccount("INTEREST_INCOME", "Interest Income", LedgerAccountType.INCOME, null, FIXED_NOW),
                new LedgerAccount("PENALTY_RECEIVABLE", "Penalty Receivable", LedgerAccountType.ASSET, null, FIXED_NOW),
                new LedgerAccount("PENALTY_INCOME", "Penalty Income", LedgerAccountType.INCOME, null, FIXED_NOW),
                new LedgerAccount("WRITE_OFF_EXPENSE", "Write Off Expense", LedgerAccountType.EXPENSE, null, FIXED_NOW)
        ));
        adminPrincipal = new AuthPrincipal(1L, "admin@truedue.test", Set.of(RoleName.ADMIN.name()));
    }

    @Test
    void partPrepaymentReducesEmiAndTenureAndForeclosureClosesAccountWithBalancedLedger() {
        LoanAccount emiLoan = createDisbursedLoan("LN-PRE-EMI", 101L, new BigDecimal("10000.00"), 6);

        // Reduce EMI mode keeps 6 future installments with smaller EMI
        RepaymentResult emiReduced = repaymentService.recordRepayment(
                emiLoan.getId(),
                "prepay-emi-1",
                new CreateRepaymentRequest(new BigDecimal("4000.00"), PaymentMethod.UPI, RepaymentMode.PART_PREPAYMENT_REDUCE_EMI),
                adminPrincipal
        );
        assertThat(emiReduced.response().outstandingPrincipal()).isEqualByComparingTo("6000.00");
        List<EmiInstallment> rebuiltSameTenure = emiInstallmentRepository
                .findByLoanAccountIdOrderByInstallmentNumberAsc(emiLoan.getId());
        assertThat(rebuiltSameTenure).hasSize(6);
        assertThat(rebuiltSameTenure.stream().map(EmiInstallment::getPrincipalDue).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("6000.00");

        // Reduce Tenure mode shortens remaining installments while keeping EMI <= original
        LoanAccount tenureLoan = createDisbursedLoan("LN-PRE-TEN", 102L, new BigDecimal("10000.00"), 6);
        RepaymentResult tenureReduced = repaymentService.recordRepayment(
                tenureLoan.getId(),
                "prepay-ten-1",
                new CreateRepaymentRequest(new BigDecimal("5000.00"), PaymentMethod.BANK_TRANSFER, RepaymentMode.PART_PREPAYMENT_REDUCE_TENURE),
                adminPrincipal
        );
        assertThat(tenureReduced.response().outstandingPrincipal()).isEqualByComparingTo("5000.00");
        List<EmiInstallment> shortenedSchedule = emiInstallmentRepository
                .findByLoanAccountIdOrderByInstallmentNumberAsc(tenureLoan.getId());
        assertThat(shortenedSchedule).hasSizeLessThan(6);

        // Foreclosure quote & payoff
        ForeclosureQuoteResponse quote = loanAccountService.getForeclosureQuote(tenureLoan.getId(), adminPrincipal);
        assertThat(quote.outstandingPrincipal()).isEqualByComparingTo("5000.00");
        assertThat(quote.totalPayoffAmount()).isGreaterThanOrEqualTo(new BigDecimal("5000.00"));

        assertThatThrownBy(() -> repaymentService.recordRepayment(
                tenureLoan.getId(),
                "foreclose-wrong",
                new CreateRepaymentRequest(new BigDecimal("4999.00"), PaymentMethod.UPI, RepaymentMode.FORECLOSURE),
                adminPrincipal
        )).isInstanceOf(BadRequestException.class);

        RepaymentResult closed = repaymentService.recordRepayment(
                tenureLoan.getId(),
                "foreclose-ok",
                new CreateRepaymentRequest(quote.totalPayoffAmount(), PaymentMethod.UPI, RepaymentMode.FORECLOSURE),
                adminPrincipal
        );
        assertThat(closed.response().accountStatus()).isEqualTo(LoanAccountStatus.CLOSED);
        assertThat(closed.response().outstandingPrincipal()).isEqualByComparingTo("0.00");
        assertThat(closed.response().outstandingInterest()).isEqualByComparingTo("0.00");

        List<EmiInstallment> settled = emiInstallmentRepository
                .findByLoanAccountIdOrderByInstallmentNumberAsc(tenureLoan.getId());
        assertThat(settled).allSatisfy(row -> assertThat(row.getStatus()).isEqualTo(EmiInstallmentStatus.PAID));
        assertLedgerBalanced(closed.response().paymentReference(), quote.totalPayoffAmount());
    }

    @Test
    void writeOffRequiresDelinquentNpaAndPostsBalancedExpenseLedgerEntries() {
        LoanAccount activeLoan = createDisbursedLoan("LN-WO-ACT", 201L, new BigDecimal("10000.00"), 6);
        assertThatThrownBy(() -> writeOffService.writeOff(activeLoan.getId(), "Too early"))
                .isInstanceOf(ConflictException.class);

        ReflectionTestUtils.setField(activeLoan, "status", LoanAccountStatus.DELINQUENT);
        ReflectionTestUtils.setField(activeLoan, "classification", OverdueClassification.NPA);
        ReflectionTestUtils.setField(activeLoan, "dpd", 95);
        ReflectionTestUtils.setField(activeLoan, "accruedPenalty", new BigDecimal("250.00"));
        loanAccountRepository.save(activeLoan);

        LoanAccountResponse writtenOff = writeOffService.writeOff(activeLoan.getId(), "Borrower default after 95 DPD");
        assertThat(writtenOff.status()).isEqualTo("WRITTEN_OFF");
        assertThat(writtenOff.writeOffReason()).isEqualTo("Borrower default after 95 DPD");
        assertThat(writtenOff.outstandingPrincipal()).isEqualByComparingTo("0.00");
        assertThat(writtenOff.accruedPenalty()).isEqualByComparingTo("0.00");

        assertLedgerBalanced("WO-LN-WO-ACT", new BigDecimal("10250.00"));
        List<AuditLog> audits = auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtAscIdAsc(
                "LOAN_ACCOUNT", activeLoan.getId());
        assertThat(audits).extracting(AuditLog::getAction).containsExactly("ACCOUNT_WRITTEN_OFF");
    }

    private LoanAccount createDisbursedLoan(String number, long applicationId, BigDecimal principal, int tenure) {
        LocalDate firstDueDate = LocalDate.ofInstant(DISBURSED_AT, ZoneOffset.UTC).plusMonths(1);
        List<EmiScheduleRow> rows = scheduleGenerator.generate(principal, new BigDecimal("12.0000"), tenure, firstDueDate);
        BigDecimal totalInterest = rows.stream().map(EmiScheduleRow::interest).reduce(BigDecimal.ZERO, BigDecimal::add);

        LoanAccount saved = loanAccountRepository.save(new LoanAccount(
                number, applicationId, 20L, 30L, principal, new BigDecimal("12.0000"),
                tenure, totalInterest, firstDueDate, DISBURSED_AT
        ));
        emiInstallmentRepository.saveAll(rows.stream()
                .map(r -> new EmiInstallment(
                        saved.getId(), r.number(), r.dueDate(), r.principal(), r.interest(), r.emi(), DISBURSED_AT
                ))
                .toList());
        return saved;
    }

    private void assertLedgerBalanced(String ref, BigDecimal expected) {
        List<LedgerEntry> entries = ledgerEntryRepository.findByTransactionRefOrderByIdAsc(ref);
        BigDecimal debits = entries.stream()
                .filter(e -> e.getEntryType() == LedgerEntryType.DEBIT)
                .map(LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credits = entries.stream()
                .filter(e -> e.getEntryType() == LedgerEntryType.CREDIT)
                .map(LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debits).isEqualByComparingTo(expected);
        assertThat(credits).isEqualByComparingTo(expected);
    }

    @Configuration
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = {
            LoanAccountRepository.class,
            LedgerAccountRepository.class,
            AuditLogRepository.class
    })
    static class Config {

        @Bean(destroyMethod = "close")
        DataSource dataSource() {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl("jdbc:h2:mem:servicing_expansion_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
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
                    LedgerAccount.class.getPackageName(),
                    AuditLog.class.getPackageName()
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
        OutboxService outboxService() {
            return mock(OutboxService.class);
        }

        @Bean
        AuditService auditService(AuditLogRepository auditLogRepository, Clock clock) {
            return new AuditService(auditLogRepository, clock);
        }

        @Bean
        LedgerService ledgerService(LedgerEntryRepository ledgerEntryRepository, Clock clock) {
            return new DoubleEntryLedgerService(ledgerEntryRepository, clock);
        }

        @Bean
        EmiCalculator emiCalculator() {
            return new ReducingBalanceEmiCalculator();
        }

        @Bean
        ScheduleGenerator scheduleGenerator(EmiCalculator emiCalculator) {
            return new ReducingBalanceScheduleGenerator(emiCalculator);
        }

        @Bean
        LoanAccountService loanAccountService(
                LoanAccountRepository loanAccountRepository,
                EmiInstallmentRepository emiInstallmentRepository,
                CustomerQueryService customerQueryService,
                Clock clock
        ) {
            return new LoanAccountService(loanAccountRepository, emiInstallmentRepository, customerQueryService, clock);
        }

        @Bean
        LoanAccountWriteOffService writeOffService(
                LoanAccountRepository loanAccountRepository,
                LedgerAccountRepository ledgerAccountRepository,
                LedgerService ledgerService,
                AuditService auditService,
                Clock clock
        ) {
            return new LoanAccountWriteOffService(
                    loanAccountRepository, ledgerAccountRepository, ledgerService, auditService, clock
            );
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
                EmiCalculator emiCalculator,
                ScheduleGenerator scheduleGenerator,
                ObjectMapper objectMapper,
                Clock clock
        ) {
            return new RepaymentService(
                    loanAccountRepository, emiInstallmentRepository, repaymentRepository,
                    idempotencyRecordRepository, customerQueryService, ledgerAccountRepository,
                    ledgerService, auditService, outboxService, emiCalculator, scheduleGenerator,
                    objectMapper, clock
            );
        }
    }
}
