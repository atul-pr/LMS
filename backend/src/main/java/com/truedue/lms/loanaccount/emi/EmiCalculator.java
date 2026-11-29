package com.truedue.lms.loanaccount.emi;

import java.math.BigDecimal;

/**
 * Computes fixed monthly EMI under the reducing-balance method (HALF_UP, 2 decimals).
 */
public interface EmiCalculator {

    BigDecimal calculate(BigDecimal principal, BigDecimal annualRatePercent, int tenureMonths);
}
