package com.truedue.lms.monitoring.dto;

import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.monitoring.domain.OverdueClassification;
import java.math.BigDecimal;
import java.time.LocalDate;

public record RiskyAccountResponse(
        long riskRank,
        Long loanAccountId,
        String accountNumber,
        Long customerId,
        int dpd,
        OverdueClassification classification,
        LoanAccountStatus status,
        BigDecimal totalOutstanding,
        BigDecimal overdueAmount,
        LocalDate nextDueDate
) {
}
