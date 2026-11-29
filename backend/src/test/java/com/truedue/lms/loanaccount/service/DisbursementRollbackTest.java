package com.truedue.lms.loanaccount.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.truedue.lms.audit.repository.AuditLogRepository;
import com.truedue.lms.audit.service.AuditService;
import com.truedue.lms.common.outbox.OutboxService;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.integration.CreditScoreService;
import com.truedue.lms.integration.KycService;
import com.truedue.lms.ledger.entity.LedgerAccount;
import com.truedue.lms.ledger.entity.LedgerAccountType;
import com.truedue.lms.ledger.repository.LedgerAccountRepository;
import com.truedue.lms.ledger.service.LedgerService;
import com.truedue.lms.loanaccount.emi.EmiScheduleRow;
import com.truedue.lms.loanaccount.emi.ScheduleGenerator;
import com.truedue.lms.loanaccount.entity.LoanAccount;
import com.truedue.lms.loanaccount.repository.EmiInstallmentRepository;
import com.truedue.lms.loanaccount.repository.LoanAccountRepository;
import com.truedue.lms.origination.entity.LoanApplication;
import com.truedue.lms.origination.entity.LoanProduct;
import com.truedue.lms.origination.entity.LoanProductStatus;
import com.truedue.lms.origination.repository.LoanApplicationRepository;
import com.truedue.lms.origination.repository.LoanProductRepository;
import com.truedue.lms.origination.service.LoanApplicationService;
import com.truedue.lms.origination.statemachine.LoanStateMachine;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

@SpringJUnitConfig(classes = DisbursementRollbackTest.Config.class)
class DisbursementRollbackTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-11-29T12:00:00Z");

    @Autowired
    private DisbursementService disbursementService;

    @Autowired
    private LoanApplicationRepository loanApplicationRepository;

    @Autowired
    private LoanAccountRepository loanAccountRepository;

    @Autowired
    private EmiInstallmentRepository emiInstallmentRepository;

    @Autowired
    private ScheduleGenerator scheduleGenerator;

    @Autowired
    private LedgerAccountRepository ledgerAccountRepository;

    @Autowired
    private LedgerService ledgerService;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private RecordingTransactionManager transactionManager;

    @BeforeEach
    void resetState() {
        reset(
                loanApplicationRepository,
                loanAccountRepository,
                emiInstallmentRepository,
                scheduleGenerator,
                ledgerAccountRepository,
                ledgerService,
                auditLogRepository
        );
        transactionManager.reset();
    }

    @Test
    void ledgerPostingFailureRollsBackEntireDisbursementTransaction() {
        AuthPrincipal approver = new AuthPrincipal(301L, "approver@truedue.test", Set.of("APPROVER"));
        LoanApplication approved = approvedApplication(55L, 11L);

        when(loanAccountRepository.existsByApplicationId(55L)).thenReturn(false);
        when(loanApplicationRepository.findWithProductById(55L)).thenReturn(Optional.of(approved));
        when(loanApplicationRepository.save(approved)).thenReturn(approved);
        when(auditLogRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(scheduleGenerator.generate(any(), any(), eqInt(), any())).thenReturn(List.of(
                new EmiScheduleRow(1, LocalDate.of(2026, 12, 29), new BigDecimal("50000.00"),
                        new BigDecimal("500.00"), new BigDecimal("50500.00"), BigDecimal.ZERO)
        ));
        when(loanAccountRepository.save(any(LoanAccount.class))).thenAnswer(inv -> {
            LoanAccount acc = inv.getArgument(0);
            ReflectionTestUtils.setField(acc, "id", 77L);
            return acc;
        });
        when(ledgerAccountRepository.findByCode("LOAN_RECEIVABLE"))
                .thenReturn(Optional.of(new LedgerAccount("LOAN_RECEIVABLE", "Loans Receivable", LedgerAccountType.ASSET, null, FIXED_NOW)));
        when(ledgerAccountRepository.findByCode("CASH"))
                .thenReturn(Optional.of(new LedgerAccount("CASH", "Cash", LedgerAccountType.ASSET, null, FIXED_NOW)));
        when(ledgerService.postTransaction(any(), any()))
                .thenThrow(new IllegalStateException("Ledger balance failure"));

        assertThatThrownBy(() -> disbursementService.disburse(55L, approver))
                .isInstanceOf(IllegalStateException.class);

        verify(loanAccountRepository).save(any(LoanAccount.class));
        verify(emiInstallmentRepository).saveAll(any());
        assertThat(transactionManager.begun.get()).isEqualTo(1);
        assertThat(transactionManager.committed.get()).isZero();
        assertThat(transactionManager.rolledBack.get()).isEqualTo(1);
    }

    private static int eqInt() {
        return org.mockito.ArgumentMatchers.eq(1);
    }

    private LoanApplication approvedApplication(Long id, Long customerId) {
        LoanProduct product = new LoanProduct(
                "PL-STD", "Personal Loan", new BigDecimal("10000.00"), new BigDecimal("500000.00"),
                new BigDecimal("12.0000"), new BigDecimal("1.0000"), 1, 60, LoanProductStatus.ACTIVE, FIXED_NOW
        );
        ReflectionTestUtils.setField(product, "id", 1L);
        LoanApplication app = new LoanApplication(
                "APP-0055", customerId, product, new BigDecimal("50000.00"), 1, "Personal", FIXED_NOW
        );
        ReflectionTestUtils.setField(app, "id", id);
        ReflectionTestUtils.setField(app, "version", 2L);
        app.markSubmitted(FIXED_NOW);
        app.markUnderReview(201L, "VERIFIED", 780, FIXED_NOW);
        app.markApproved(301L, FIXED_NOW);
        return app;
    }

    @Configuration
    @EnableTransactionManagement
    static class Config {

        @Bean
        RecordingTransactionManager transactionManager() {
            return new RecordingTransactionManager();
        }

        @Bean
        LoanApplicationRepository loanApplicationRepository() {
            return mock(LoanApplicationRepository.class);
        }

        @Bean
        LoanProductRepository loanProductRepository() {
            return mock(LoanProductRepository.class);
        }

        @Bean
        CustomerQueryService customerQueryService() {
            return mock(CustomerQueryService.class);
        }

        @Bean
        LoanStateMachine loanStateMachine() {
            return mock(LoanStateMachine.class);
        }

        @Bean
        KycService kycService() {
            return mock(KycService.class);
        }

        @Bean
        CreditScoreService creditScoreService() {
            return mock(CreditScoreService.class);
        }

        @Bean
        AuditLogRepository auditLogRepository() {
            return mock(AuditLogRepository.class);
        }

        @Bean
        LoanAccountRepository loanAccountRepository() {
            return mock(LoanAccountRepository.class);
        }

        @Bean
        EmiInstallmentRepository emiInstallmentRepository() {
            return mock(EmiInstallmentRepository.class);
        }

        @Bean
        ScheduleGenerator scheduleGenerator() {
            return mock(ScheduleGenerator.class);
        }

        @Bean
        LedgerAccountRepository ledgerAccountRepository() {
            return mock(LedgerAccountRepository.class);
        }

        @Bean
        LedgerService ledgerService() {
            return mock(LedgerService.class);
        }

        @Bean
        Clock clock() {
            return Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        }

        @Bean
        AuditService auditService(AuditLogRepository auditLogRepository, Clock clock) {
            return new AuditService(auditLogRepository, clock);
        }

        @Bean
        OutboxService outboxService() {
            return mock(OutboxService.class);
        }

        @Bean
        LoanApplicationService loanApplicationService(
                LoanApplicationRepository loanApplicationRepository,
                LoanProductRepository loanProductRepository,
                CustomerQueryService customerQueryService,
                LoanStateMachine loanStateMachine,
                KycService kycService,
                CreditScoreService creditScoreService,
                AuditService auditService,
                OutboxService outboxService,
                Clock clock
        ) {
            return new LoanApplicationService(
                    loanApplicationRepository, loanProductRepository, customerQueryService,
                    loanStateMachine, kycService, creditScoreService, auditService, outboxService, clock
            );
        }

        @Bean
        DisbursementService disbursementService(
                LoanApplicationService loanApplicationService,
                LoanAccountRepository loanAccountRepository,
                EmiInstallmentRepository emiInstallmentRepository,
                ScheduleGenerator scheduleGenerator,
                LedgerAccountRepository ledgerAccountRepository,
                LedgerService ledgerService,
                Clock clock
        ) {
            return new DisbursementService(
                    loanApplicationService, loanAccountRepository, emiInstallmentRepository,
                    scheduleGenerator, ledgerAccountRepository, ledgerService, clock
            );
        }
    }

    static class RecordingTransactionManager extends AbstractPlatformTransactionManager {

        final AtomicInteger begun = new AtomicInteger();
        final AtomicInteger committed = new AtomicInteger();
        final AtomicInteger rolledBack = new AtomicInteger();
        private final ThreadLocal<Boolean> activeTx = ThreadLocal.withInitial(() -> false);
        private final ThreadLocal<Boolean> rollbackOnly = ThreadLocal.withInitial(() -> false);

        void reset() {
            begun.set(0);
            committed.set(0);
            rolledBack.set(0);
            activeTx.set(false);
            rollbackOnly.set(false);
        }

        @Override
        protected Object doGetTransaction() {
            return activeTx.get();
        }

        @Override
        protected boolean isExistingTransaction(Object transaction) {
            return Boolean.TRUE.equals(transaction);
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            activeTx.set(true);
            rollbackOnly.set(false);
            begun.incrementAndGet();
        }

        @Override
        protected void doSetRollbackOnly(DefaultTransactionStatus status) {
            rollbackOnly.set(true);
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            boolean wasRollbackOnly = rollbackOnly.get();
            activeTx.set(false);
            rollbackOnly.set(false);
            if (wasRollbackOnly) {
                rolledBack.incrementAndGet();
            } else {
                committed.incrementAndGet();
            }
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            activeTx.set(false);
            rollbackOnly.set(false);
            rolledBack.incrementAndGet();
        }
    }
}
