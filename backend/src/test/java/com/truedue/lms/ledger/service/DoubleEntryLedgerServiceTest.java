package com.truedue.lms.ledger.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;

import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.ledger.entity.LedgerAccount;
import com.truedue.lms.ledger.entity.LedgerAccountType;
import com.truedue.lms.ledger.entity.LedgerEntry;
import com.truedue.lms.ledger.entity.LedgerEntryType;
import com.truedue.lms.ledger.repository.LedgerEntryRepository;
import com.truedue.lms.ledger.service.LedgerService.Line;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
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

@SpringJUnitConfig(classes = DoubleEntryLedgerServiceTest.Config.class)
class DoubleEntryLedgerServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-11-29T12:00:00Z");

    @Autowired
    private LedgerService ledgerService;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    private RecordingTransactionManager transactionManager;

    private LedgerAccount cashAccount;
    private LedgerAccount loanReceivableAccount;

    @BeforeEach
    void setUp() {
        reset(ledgerEntryRepository);
        transactionManager.reset();
        cashAccount = buildAccount(1L, "CASH-CTRL", "Cash Control", LedgerAccountType.ASSET);
        loanReceivableAccount = buildAccount(2L, "LOAN-REC", "Loan Receivable", LedgerAccountType.ASSET);
    }

    @Test
    void balancedTransactionSavesAllLines() {
        List<LedgerEntry> persisted = new ArrayList<>();
        lenient().when(ledgerEntryRepository.save(any(LedgerEntry.class))).thenAnswer(inv -> {
            LedgerEntry entry = inv.getArgument(0);
            ReflectionTestUtils.setField(entry, "id", (long) (persisted.size() + 1));
            persisted.add(entry);
            return entry;
        });
        lenient().when(ledgerEntryRepository.saveAll(any())).thenAnswer(inv -> {
            Iterable<LedgerEntry> entries = inv.getArgument(0);
            List<LedgerEntry> out = new ArrayList<>();
            for (LedgerEntry entry : entries) {
                ReflectionTestUtils.setField(entry, "id", (long) (persisted.size() + 1));
                persisted.add(entry);
                out.add(entry);
            }
            return out;
        });

        List<Line> lines = List.of(
                new Line(loanReceivableAccount, LedgerEntryType.DEBIT, new BigDecimal("50000.00")),
                new Line(cashAccount, LedgerEntryType.CREDIT, new BigDecimal("50000.00"))
        );

        List<LedgerEntry> result = ledgerService.postTransaction("DISB-001", lines);

        assertThat(result).hasSize(2);
        assertThat(persisted).hasSize(2);
        assertThat(result).allSatisfy(entry ->
                assertThat(entry.getTransactionRef()).isEqualTo("DISB-001"));
        assertThat(transactionManager.committed.get()).isEqualTo(1);
    }

    @Test
    void unbalancedTransactionIsRejectedWithoutSaving() {
        List<Line> unbalanced = List.of(
                new Line(loanReceivableAccount, LedgerEntryType.DEBIT, new BigDecimal("50000.00")),
                new Line(cashAccount, LedgerEntryType.CREDIT, new BigDecimal("49999.99"))
        );

        assertThatThrownBy(() -> ledgerService.postTransaction("DISB-002", unbalanced))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(ledgerEntryRepository);
    }

    @Test
    void zeroOrNegativeAmountIsRejectedWithoutSaving() {
        List<Line> zeroAmount = List.of(
                new Line(loanReceivableAccount, LedgerEntryType.DEBIT, BigDecimal.ZERO),
                new Line(cashAccount, LedgerEntryType.CREDIT, BigDecimal.ZERO)
        );
        assertThatThrownBy(() -> ledgerService.postTransaction("DISB-003", zeroAmount))
                .isInstanceOf(BadRequestException.class);

        List<Line> negativeAmount = List.of(
                new Line(loanReceivableAccount, LedgerEntryType.DEBIT, new BigDecimal("-100.00")),
                new Line(cashAccount, LedgerEntryType.CREDIT, new BigDecimal("-100.00"))
        );
        assertThatThrownBy(() -> ledgerService.postTransaction("DISB-004", negativeAmount))
                .isInstanceOf(BadRequestException.class);

        verifyNoInteractions(ledgerEntryRepository);
    }

    @Test
    void nullOrBlankReferenceAndInsufficientOrIncompleteLinesAreRejected() {
        Line validDebit = new Line(loanReceivableAccount, LedgerEntryType.DEBIT, new BigDecimal("100.00"));
        Line validCredit = new Line(cashAccount, LedgerEntryType.CREDIT, new BigDecimal("100.00"));
        List<Line> validPair = List.of(validDebit, validCredit);

        assertThatThrownBy(() -> ledgerService.postTransaction(null, validPair))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> ledgerService.postTransaction("   ", validPair))
                .isInstanceOf(BadRequestException.class);

        assertThatThrownBy(() -> ledgerService.postTransaction("REF-NULL-LINES", null))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> ledgerService.postTransaction("REF-ONE-LINE", List.of(validDebit)))
                .isInstanceOf(BadRequestException.class);

        List<Line> withNullLine = new ArrayList<>();
        withNullLine.add(validDebit);
        withNullLine.add(null);
        assertThatThrownBy(() -> ledgerService.postTransaction("REF-NULL-ELEMENT", withNullLine))
                .isInstanceOf(BadRequestException.class);

        assertThatThrownBy(() -> ledgerService.postTransaction(
                "REF-MISSING-ACCOUNT",
                List.of(new Line(null, LedgerEntryType.DEBIT, new BigDecimal("10.00")), validCredit)
        )).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> ledgerService.postTransaction(
                "REF-MISSING-TYPE",
                List.of(new Line(loanReceivableAccount, null, new BigDecimal("10.00")), validCredit)
        )).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> ledgerService.postTransaction(
                "REF-MISSING-AMOUNT",
                List.of(new Line(loanReceivableAccount, LedgerEntryType.DEBIT, null), validCredit)
        )).isInstanceOf(BadRequestException.class);

        verifyNoInteractions(ledgerEntryRepository);
    }

    @Test
    void failureOnSecondLineRollsBackTransactionSoFirstLineIsNotCommitted() {
        AtomicInteger saveCalls = new AtomicInteger();
        lenient().when(ledgerEntryRepository.save(any(LedgerEntry.class))).thenAnswer(inv -> {
            if (saveCalls.incrementAndGet() == 2) {
                throw new IllegalStateException("Simulated DB write failure on second line");
            }
            return inv.getArgument(0);
        });
        lenient().when(ledgerEntryRepository.saveAll(any()))
                .thenThrow(new IllegalStateException("Simulated DB write failure on second line"));

        List<Line> lines = List.of(
                new Line(loanReceivableAccount, LedgerEntryType.DEBIT, new BigDecimal("50000.00")),
                new Line(cashAccount, LedgerEntryType.CREDIT, new BigDecimal("50000.00"))
        );

        assertThatThrownBy(() -> ledgerService.postTransaction("DISB-005", lines))
                .isInstanceOf(IllegalStateException.class);
        assertThat(transactionManager.committed.get()).isZero();
        assertThat(transactionManager.rolledBack.get()).isEqualTo(1);
    }

    private LedgerAccount buildAccount(Long id, String code, String name, LedgerAccountType type) {
        LedgerAccount account = new LedgerAccount(code, name, type, null, FIXED_NOW);
        ReflectionTestUtils.setField(account, "id", id);
        return account;
    }

    @Configuration
    @EnableTransactionManagement
    static class Config {

        @Bean
        RecordingTransactionManager transactionManager() {
            return new RecordingTransactionManager();
        }

        @Bean
        LedgerEntryRepository ledgerEntryRepository() {
            return mock(LedgerEntryRepository.class);
        }

        @Bean
        Clock clock() {
            return Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        }

        @Bean
        LedgerService ledgerService(LedgerEntryRepository ledgerEntryRepository, Clock clock) {
            return new DoubleEntryLedgerService(ledgerEntryRepository, clock);
        }
    }

    static class RecordingTransactionManager extends AbstractPlatformTransactionManager {

        final AtomicInteger committed = new AtomicInteger();
        final AtomicInteger rolledBack = new AtomicInteger();

        void reset() {
            committed.set(0);
            rolledBack.set(0);
        }

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            committed.incrementAndGet();
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rolledBack.incrementAndGet();
        }
    }
}
