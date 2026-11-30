package com.truedue.lms.loanaccount.emi;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/**
 * Reducing-balance EMI calculator using BigDecimal only and HALF_UP (2 decimals).
 */
@Component
public class ReducingBalanceEmiCalculator implements EmiCalculator {

    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal MONTHS_PER_YEAR = BigDecimal.valueOf(12);

    @Override
    public BigDecimal calculate(BigDecimal principal, BigDecimal annualRatePercent, int tenureMonths) {
        validateInputs(principal, annualRatePercent, tenureMonths);

        BigDecimal monthlyRate = annualRatePercent
                .divide(ONE_HUNDRED, MathContext.DECIMAL128)
                .divide(MONTHS_PER_YEAR, MathContext.DECIMAL128);

        if (monthlyRate.compareTo(BigDecimal.ZERO) == 0) {
            return principal.divide(BigDecimal.valueOf(tenureMonths), 2, RoundingMode.HALF_UP);
        }

        BigDecimal onePlusRate = BigDecimal.ONE.add(monthlyRate, MathContext.DECIMAL128);
        BigDecimal growthFactor = onePlusRate.pow(tenureMonths, MathContext.DECIMAL128);
        BigDecimal numerator = principal
                .multiply(monthlyRate, MathContext.DECIMAL128)
                .multiply(growthFactor, MathContext.DECIMAL128);
        BigDecimal denominator = growthFactor.subtract(BigDecimal.ONE, MathContext.DECIMAL128);

        return numerator.divide(denominator, 2, RoundingMode.HALF_UP);
    }

    private void validateInputs(BigDecimal principal, BigDecimal annualRatePercent, int tenureMonths) {
        if (principal == null || principal.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Principal must be positive");
        }
        if (annualRatePercent == null || annualRatePercent.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Annual interest rate must be non-negative");
        }
        if (tenureMonths < 1) {
            throw new IllegalArgumentException("Tenure months must be at least 1");
        }
    }
}
