package com.truedue.lms.loanaccount.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ForeclosureQuoteResponse(
        Long loanAccountId,
        String accountNumber,
        LocalDate quoteDate,
        BigDecimal outstandingPrincipal,
        BigDecimal accruedInterestDue,
        BigDecimal accruedPenaltyDue,
        BigDecimal totalPayoffAmount
) {
}
