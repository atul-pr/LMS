package com.truedue.lms.ledger.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.ledger.dto.TrialBalanceResponse;
import com.truedue.lms.ledger.entity.LedgerAccount;
import com.truedue.lms.ledger.entity.LedgerAccountType;
import com.truedue.lms.ledger.entity.LedgerEntryType;
import com.truedue.lms.ledger.repository.LedgerAccountRepository;
import com.truedue.lms.ledger.repository.LedgerEntryRepository;
import com.truedue.lms.ledger.repository.LedgerEntryRepository.AccountEntrySum;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

class LedgerQueryServiceTest {

    @Test
    void trialBalanceAggregatesNormalBalancesAndVerifiesParity() {
        LedgerAccountRepository accountRepo = mock(LedgerAccountRepository.class);
        LedgerEntryRepository entryRepo = mock(LedgerEntryRepository.class);
        LedgerQueryService service = new LedgerQueryService(accountRepo, entryRepo);

        LedgerAccount cash = account(1L, "CASH", "Cash Control", LedgerAccountType.ASSET);
        LedgerAccount receivable = account(2L, "LOAN_RECEIVABLE", "Loan Receivable", LedgerAccountType.ASSET);
        LedgerAccount interest = account(3L, "INTEREST_INCOME", "Interest Income", LedgerAccountType.INCOME);

        when(accountRepo.findAll(any(Sort.class))).thenReturn(List.of(cash, interest, receivable));
        when(entryRepo.summarizeByAccountAndType(
                Instant.parse("2026-12-01T00:00:00Z"),
                Instant.parse("2026-12-02T00:00:00Z")
        )).thenReturn(List.of(
                sum(2L, LedgerEntryType.DEBIT, "100000.00"),
                sum(1L, LedgerEntryType.CREDIT, "100000.00"),
                sum(1L, LedgerEntryType.DEBIT, "9000.00"),
                sum(2L, LedgerEntryType.CREDIT, "8000.00"),
                sum(3L, LedgerEntryType.CREDIT, "1000.00")
        ));

        TrialBalanceResponse response = service.getTrialBalance(
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 1)
        );

        assertThat(response.balanced()).isTrue();
        assertThat(response.totalDebits()).isEqualByComparingTo("109000.00");
        assertThat(response.totalCredits()).isEqualByComparingTo("109000.00");
        assertThat(response.variance()).isEqualByComparingTo("0.00");
        assertThat(response.accounts()).hasSize(3);

        var cashRow = response.accounts().stream().filter(a -> "CASH".equals(a.code())).findFirst().orElseThrow();
        assertThat(cashRow.netBalance()).isEqualByComparingTo("-91000.00");
        assertThat(cashRow.normalSide()).isEqualTo("DEBIT");

        var incomeRow = response.accounts().stream()
                .filter(a -> "INTEREST_INCOME".equals(a.code()))
                .findFirst()
                .orElseThrow();
        assertThat(incomeRow.netBalance()).isEqualByComparingTo("1000.00");
        assertThat(incomeRow.normalSide()).isEqualTo("CREDIT");
    }

    @Test
    void rejectsInvertedDateRange() {
        LedgerQueryService service = new LedgerQueryService(
                mock(LedgerAccountRepository.class),
                mock(LedgerEntryRepository.class)
        );

        assertThatThrownBy(() -> service.getTrialBalance(
                LocalDate.of(2026, 12, 5),
                LocalDate.of(2026, 12, 1)
        )).isInstanceOf(BadRequestException.class);
    }

    private LedgerAccount account(Long id, String code, String name, LedgerAccountType type) {
        LedgerAccount account = new LedgerAccount(code, name, type, null, Instant.parse("2026-11-01T00:00:00Z"));
        ReflectionTestUtils.setField(account, "id", id);
        return account;
    }

    private AccountEntrySum sum(Long accountId, LedgerEntryType type, String amount) {
        BigDecimal value = new BigDecimal(amount);
        return new AccountEntrySum() {
            @Override
            public Long getAccountId() {
                return accountId;
            }

            @Override
            public LedgerEntryType getEntryType() {
                return type;
            }

            @Override
            public BigDecimal getTotalAmount() {
                return value;
            }
        };
    }
}
