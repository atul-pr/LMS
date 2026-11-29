package com.truedue.lms.loanaccount.emi;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Single reducing-balance amortization row; monetary amounts use scale 2 with HALF_UP rounding.
 */
public record EmiScheduleRow(
        int number,
        LocalDate dueDate,
        BigDecimal principal,
        BigDecimal interest,
        BigDecimal emi,
        BigDecimal closingBalance
) {
}
