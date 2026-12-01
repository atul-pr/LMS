package com.truedue.lms.loanaccount.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.customer.service.CustomerQueryService.CustomerSummary;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.loanaccount.repository.LoanAccountRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class LoanAccountExposureLookupTest {

    @Mock
    private CustomerQueryService customerQueryService;

    @Mock
    private LoanAccountRepository loanAccountRepository;

    private LoanAccountExposureLookup lookup;

    @BeforeEach
    void setUp() {
        lookup = new LoanAccountExposureLookup(customerQueryService, loanAccountRepository);
    }

    @Test
    void returnsTrueOnlyWhenCustomerHasActiveOrDelinquentLoan() {
        CustomerSummary customer = new CustomerSummary(
                11L,
                101L,
                "Aarav",
                "aarav@truedue.test",
                "XXXX-4321",
                LocalDate.of(1994, 5, 14),
                "VERIFIED",
                new BigDecimal("75000.00")
        );
        when(customerQueryService.findByUserId(101L)).thenReturn(Optional.of(customer));
        when(loanAccountRepository.existsByCustomerIdAndStatusIn(
                11L,
                EnumSet.of(LoanAccountStatus.ACTIVE, LoanAccountStatus.DELINQUENT)
        )).thenReturn(true);

        assertThat(lookup.hasActiveLoansForUser(101L)).isTrue();
        assertThat(lookup.hasActiveLoansForUser(null)).isFalse();
        verify(loanAccountRepository).existsByCustomerIdAndStatusIn(
                11L,
                EnumSet.of(LoanAccountStatus.ACTIVE, LoanAccountStatus.DELINQUENT)
        );
    }
}
