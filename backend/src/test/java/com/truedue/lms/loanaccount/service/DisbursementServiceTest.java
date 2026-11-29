package com.truedue.lms.loanaccount.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.customer.service.CustomerQueryService.CustomerSummary;
import com.truedue.lms.ledger.entity.LedgerAccount;
import com.truedue.lms.ledger.entity.LedgerAccountType;
import com.truedue.lms.ledger.entity.LedgerEntryType;
import com.truedue.lms.ledger.repository.LedgerAccountRepository;
import com.truedue.lms.ledger.service.LedgerService;
import com.truedue.lms.ledger.service.LedgerService.Line;
import com.truedue.lms.loanaccount.dto.EmiScheduleItemResponse;
import com.truedue.lms.loanaccount.dto.LoanAccountResponse;
import com.truedue.lms.loanaccount.emi.EmiScheduleRow;
import com.truedue.lms.loanaccount.emi.ScheduleGenerator;
import com.truedue.lms.loanaccount.entity.EmiInstallment;
import com.truedue.lms.loanaccount.entity.LoanAccount;
import com.truedue.lms.loanaccount.repository.EmiInstallmentRepository;
import com.truedue.lms.loanaccount.repository.LoanAccountRepository;
import com.truedue.lms.origination.service.LoanApplicationService;
import com.truedue.lms.origination.service.LoanApplicationService.DisbursementApplicationView;
import com.truedue.lms.origination.statemachine.InvalidTransitionException;
import com.truedue.lms.origination.statemachine.LoanStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class DisbursementServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-11-29T12:00:00Z");

    @Mock
    private LoanApplicationService loanApplicationService;

    @Mock
    private LoanAccountRepository loanAccountRepository;

    @Mock
    private EmiInstallmentRepository emiInstallmentRepository;

    @Mock
    private ScheduleGenerator scheduleGenerator;

    @Mock
    private LedgerAccountRepository ledgerAccountRepository;

    @Mock
    private LedgerService ledgerService;

    @Mock
    private CustomerQueryService customerQueryService;

    private DisbursementService disbursementService;
    private LoanAccountService loanAccountService;

    @BeforeEach
    void setUp() {
        disbursementService = new DisbursementService(
                loanApplicationService,
                loanAccountRepository,
                emiInstallmentRepository,
                scheduleGenerator,
                ledgerAccountRepository,
                ledgerService,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );
        loanAccountService = new LoanAccountService(
                loanAccountRepository,
                emiInstallmentRepository,
                customerQueryService
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void disburseApprovedApplicationCreatesAccountScheduleAndLedgerPosting() {
        AuthPrincipal approver = new AuthPrincipal(301L, "approver@truedue.test", Set.of("APPROVER"));
        DisbursementApplicationView appView = new DisbursementApplicationView(
                55L, 11L, 1L, "PL-STD", "Personal Loan Standard",
                new BigDecimal("100000.00"), new BigDecimal("12.0000"), 2
        );
        List<EmiScheduleRow> generatedRows = List.of(
                new EmiScheduleRow(1, LocalDate.of(2026, 12, 29), new BigDecimal("49751.24"),
                        new BigDecimal("1000.00"), new BigDecimal("50751.24"), new BigDecimal("50248.76")),
                new EmiScheduleRow(2, LocalDate.of(2027, 1, 29), new BigDecimal("50248.76"),
                        new BigDecimal("502.48"), new BigDecimal("50751.24"), new BigDecimal("0.00"))
        );
        LedgerAccount receivable = ledgerAccount(1L, "LOAN_RECEIVABLE");
        LedgerAccount cash = ledgerAccount(2L, "CASH");

        when(loanAccountRepository.existsByApplicationId(55L)).thenReturn(false);
        when(loanApplicationService.markDisbursed(55L, approver)).thenReturn(appView);
        when(scheduleGenerator.generate(
                new BigDecimal("100000.00"),
                new BigDecimal("12.0000"),
                2,
                LocalDate.of(2026, 12, 29)
        )).thenReturn(generatedRows);
        when(loanAccountRepository.save(any(LoanAccount.class))).thenAnswer(inv -> {
            LoanAccount acc = inv.getArgument(0);
            ReflectionTestUtils.setField(acc, "id", 77L);
            ReflectionTestUtils.setField(acc, "version", 0L);
            return acc;
        });
        when(ledgerAccountRepository.findByCode("LOAN_RECEIVABLE")).thenReturn(Optional.of(receivable));
        when(ledgerAccountRepository.findByCode("CASH")).thenReturn(Optional.of(cash));

        LoanAccountResponse response = disbursementService.disburse(55L, approver);

        assertThat(response.id()).isEqualTo(77L);
        assertThat(response.applicationId()).isEqualTo(55L);
        assertThat(response.principalAmount()).isEqualByComparingTo("100000.00");
        assertThat(response.outstandingInterest()).isEqualByComparingTo("1502.48");
        assertThat(response.status()).isEqualTo("ACTIVE");

        ArgumentCaptor<List<EmiInstallment>> scheduleCaptor = ArgumentCaptor.forClass(List.class);
        verify(emiInstallmentRepository).saveAll(scheduleCaptor.capture());
        assertThat(scheduleCaptor.getValue()).hasSize(2);

        ArgumentCaptor<List<Line>> ledgerCaptor = ArgumentCaptor.forClass(List.class);
        verify(ledgerService).postTransaction(eq(response.accountNumber()), ledgerCaptor.capture());
        List<Line> lines = ledgerCaptor.getValue();
        assertThat(lines).hasSize(2);
        assertThat(lines.get(0)).isEqualTo(new Line(receivable, LedgerEntryType.DEBIT, new BigDecimal("100000.00")));
        assertThat(lines.get(1)).isEqualTo(new Line(cash, LedgerEntryType.CREDIT, new BigDecimal("100000.00")));
    }

    @Test
    void disburseNonApprovedApplicationThrowsInvalidTransitionAndWritesNothing() {
        AuthPrincipal approver = new AuthPrincipal(301L, "approver@truedue.test", Set.of("APPROVER"));
        when(loanAccountRepository.existsByApplicationId(55L)).thenReturn(false);
        when(loanApplicationService.markDisbursed(55L, approver))
                .thenThrow(new InvalidTransitionException(
                        LoanStatus.UNDER_REVIEW, LoanStatus.DISBURSED, com.truedue.lms.auth.entity.RoleName.APPROVER));

        assertThatThrownBy(() -> disbursementService.disburse(55L, approver))
                .isInstanceOf(InvalidTransitionException.class);
        verifyNoInteractions(scheduleGenerator, emiInstallmentRepository, ledgerService);
    }

    @Test
    void loanAccountOwnershipEnforcesCustomerScopeAndAllowsStaff() {
        LoanAccount account = new LoanAccount(
                "LN-TEST001", 55L, 11L, 1L,
                new BigDecimal("100000.00"), new BigDecimal("12.0000"), 12,
                new BigDecimal("6618.56"), LocalDate.of(2026, 12, 29), FIXED_NOW
        );
        ReflectionTestUtils.setField(account, "id", 77L);
        ReflectionTestUtils.setField(account, "version", 0L);

        when(loanAccountRepository.findById(77L)).thenReturn(Optional.of(account));
        when(emiInstallmentRepository.findByLoanAccountIdOrderByInstallmentNumberAsc(77L))
                .thenReturn(List.of(new EmiInstallment(
                        77L, 1, LocalDate.of(2026, 12, 29),
                        new BigDecimal("7884.88"), new BigDecimal("1000.00"), new BigDecimal("8884.88"), FIXED_NOW
                )));

        AuthPrincipal owner = new AuthPrincipal(101L, "owner@truedue.test", Set.of("CUSTOMER"));
        when(customerQueryService.findByUserId(101L)).thenReturn(Optional.of(
                new CustomerSummary(11L, 101L, "Owner", "owner@truedue.test", "XXXX", LocalDate.of(1994, 5, 14), "VERIFIED", new BigDecimal("80000.00"))
        ));
        assertThat(loanAccountService.getAccount(77L, owner).id()).isEqualTo(77L);
        List<EmiScheduleItemResponse> schedule = loanAccountService.getSchedule(77L, owner);
        assertThat(schedule).hasSize(1);

        AuthPrincipal other = new AuthPrincipal(102L, "other@truedue.test", Set.of("CUSTOMER"));
        when(customerQueryService.findByUserId(102L)).thenReturn(Optional.of(
                new CustomerSummary(12L, 102L, "Other", "other@truedue.test", "YYYY", LocalDate.of(1993, 1, 1), "VERIFIED", new BigDecimal("50000.00"))
        ));
        assertThatThrownBy(() -> loanAccountService.getAccount(77L, other))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> loanAccountService.getSchedule(77L, other))
                .isInstanceOf(AccessDeniedException.class);

        AuthPrincipal officer = new AuthPrincipal(201L, "officer@truedue.test", Set.of("LOAN_OFFICER"));
        assertThat(loanAccountService.getAccount(77L, officer).id()).isEqualTo(77L);
    }

    private LedgerAccount ledgerAccount(Long id, String code) {
        LedgerAccount account = new LedgerAccount(code, code, LedgerAccountType.ASSET, null, FIXED_NOW);
        ReflectionTestUtils.setField(account, "id", id);
        return account;
    }
}
