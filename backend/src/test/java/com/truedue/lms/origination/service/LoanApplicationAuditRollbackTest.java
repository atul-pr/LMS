package com.truedue.lms.origination.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.truedue.lms.audit.repository.AuditLogRepository;
import com.truedue.lms.audit.service.AuditService;
import com.truedue.lms.common.outbox.OutboxService;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.customer.service.CustomerQueryService.CustomerSummary;
import com.truedue.lms.integration.CreditScoreService;
import com.truedue.lms.integration.KycService;
import com.truedue.lms.origination.entity.LoanApplication;
import com.truedue.lms.origination.entity.LoanProduct;
import com.truedue.lms.origination.entity.LoanProductStatus;
import com.truedue.lms.origination.repository.LoanApplicationRepository;
import com.truedue.lms.origination.repository.LoanProductRepository;
import com.truedue.lms.origination.statemachine.InvalidTransitionException;
import com.truedue.lms.origination.statemachine.LoanStateMachine;
import com.truedue.lms.origination.statemachine.LoanStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

@SpringJUnitConfig(classes = LoanApplicationAuditRollbackTest.Config.class)
class LoanApplicationAuditRollbackTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-11-29T12:00:00Z");

    @Autowired
    private LoanApplicationService loanApplicationService;

    @Autowired
    private LoanApplicationRepository loanApplicationRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private CustomerQueryService customerQueryService;

    @Autowired
    private LoanStateMachine loanStateMachine;

    @Autowired
    private RecordingTransactionManager transactionManager;

    @BeforeEach
    void resetMocks() {
        reset(loanApplicationRepository, auditLogRepository, customerQueryService, loanStateMachine);
        transactionManager.resetCounts();
    }

    @Test
    void failedStatusChangeWritesNoAuditRowAndRollsBackTransaction() {
        AuthPrincipal customerPrincipal = new AuthPrincipal(101L, "customer@truedue.test", Set.of("CUSTOMER"));
        CustomerSummary customer = customerSummary(11L, 101L);
        LoanApplication existing = draftApplication(55L, 11L);

        when(loanApplicationRepository.findWithProductById(55L)).thenReturn(Optional.of(existing));
        when(customerQueryService.findByUserId(101L)).thenReturn(Optional.of(customer));
        doThrow(new InvalidTransitionException(LoanStatus.APPROVED, LoanStatus.SUBMITTED, RoleName.CUSTOMER))
                .when(loanStateMachine).validateTransition(LoanStatus.DRAFT, LoanStatus.SUBMITTED, RoleName.CUSTOMER);

        assertThatThrownBy(() -> loanApplicationService.submit(55L, customerPrincipal))
                .isInstanceOf(InvalidTransitionException.class);

        verify(auditLogRepository, never()).save(any());
        assertThat(transactionManager.begun.get()).isEqualTo(1);
        assertThat(transactionManager.committed.get()).isZero();
        assertThat(transactionManager.rolledBack.get()).isEqualTo(1);
    }

    @Test
    void auditFailureJoinsCallerTransactionAndRollsBackBoth() {
        AuthPrincipal customerPrincipal = new AuthPrincipal(101L, "customer@truedue.test", Set.of("CUSTOMER"));
        CustomerSummary customer = customerSummary(11L, 101L);
        LoanApplication existing = draftApplication(55L, 11L);

        when(loanApplicationRepository.findWithProductById(55L)).thenReturn(Optional.of(existing));
        when(customerQueryService.findByUserId(101L)).thenReturn(Optional.of(customer));
        when(loanApplicationRepository.save(existing)).thenReturn(existing);
        when(auditLogRepository.save(any())).thenThrow(new IllegalStateException("Audit write failed"));

        assertThatThrownBy(() -> loanApplicationService.submit(55L, customerPrincipal))
                .isInstanceOf(IllegalStateException.class);

        assertThat(transactionManager.begun.get()).isEqualTo(1);
        assertThat(transactionManager.committed.get()).isZero();
        assertThat(transactionManager.rolledBack.get()).isEqualTo(1);
    }

    private CustomerSummary customerSummary(Long id, Long userId) {
        return new CustomerSummary(
                id,
                userId,
                "Aarav Mehta",
                "customer@truedue.test",
                "XXXX-XXXX-4321",
                LocalDate.of(1994, 5, 14),
                "VERIFIED",
                new BigDecimal("80000.00")
        );
    }

    private LoanApplication draftApplication(Long id, Long customerId) {
        LoanProduct product = new LoanProduct(
                "PL-STD",
                "Personal Loan Standard",
                new BigDecimal("10000.00"),
                new BigDecimal("500000.00"),
                new BigDecimal("12.5000"),
                new BigDecimal("1.5000"),
                6,
                60,
                LoanProductStatus.ACTIVE,
                FIXED_NOW
        );
        ReflectionTestUtils.setField(product, "id", 1L);
        LoanApplication app = new LoanApplication(
                "APP-TEST00000001",
                customerId,
                product,
                new BigDecimal("50000.00"),
                12,
                "Home renovation",
                FIXED_NOW
        );
        ReflectionTestUtils.setField(app, "id", id);
        ReflectionTestUtils.setField(app, "version", 0L);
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
                    loanApplicationRepository,
                    loanProductRepository,
                    customerQueryService,
                    loanStateMachine,
                    kycService,
                    creditScoreService,
                    auditService,
                    outboxService,
                    clock
            );
        }
    }

    static class RecordingTransactionManager extends AbstractPlatformTransactionManager {

        final AtomicInteger begun = new AtomicInteger();
        final AtomicInteger committed = new AtomicInteger();
        final AtomicInteger rolledBack = new AtomicInteger();
        private final ThreadLocal<Boolean> activeTx = ThreadLocal.withInitial(() -> false);
        private final ThreadLocal<Boolean> rollbackOnly = ThreadLocal.withInitial(() -> false);

        void resetCounts() {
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
