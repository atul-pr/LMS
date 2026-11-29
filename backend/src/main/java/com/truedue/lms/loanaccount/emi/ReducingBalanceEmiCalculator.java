package com.truedue.lms.loanaccount.emi;

import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/**
 * Reducing-balance EMI calculator stub using BigDecimal only and HALF_UP (2 decimals).
 */
@Component
public class ReducingBalanceEmiCalculator implements EmiCalculator {

    @Override
    public BigDecimal calculate(BigDecimal principal, BigDecimal annualRatePercent, int tenureMonths) {
        // TODO: Validate principal > 0, annualRatePercent >= 0, tenureMonths >= 1.
        // TODO: Compute monthlyRate r = annualRatePercent / 100 / 12 using BigDecimal (high precision MathContext).
        // TODO: If r == 0, return principal / tenureMonths scaled to 2 decimals with RoundingMode.HALF_UP.
        // TODO: Otherwise apply reducing-balance formula: P * r * (1 + r)^n / ((1 + r)^n - 1),
        //       then round final EMI to scale 2 with RoundingMode.HALF_UP.
        throw new UnsupportedOperationException("TODO: implement ReducingBalanceEmiCalculator.calculate");
    }
}
