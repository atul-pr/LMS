package com.truedue.lms.loanaccount.emi;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Reducing-balance amortization schedule generator using BigDecimal only and HALF_UP (2 decimals).
 */
@Component
@RequiredArgsConstructor
public class ReducingBalanceScheduleGenerator implements ScheduleGenerator {

    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal MONTHS_PER_YEAR = BigDecimal.valueOf(12);

    private final EmiCalculator emiCalculator;

    @Override
    public List<EmiScheduleRow> generate(
            BigDecimal principal,
            BigDecimal annualRatePercent,
            int tenureMonths,
            LocalDate firstDueDate
    ) {
        if (firstDueDate == null) {
            throw new IllegalArgumentException("First due date is required");
        }

        BigDecimal baseEmi = emiCalculator.calculate(principal, annualRatePercent, tenureMonths);
        BigDecimal monthlyRate = annualRatePercent
                .divide(ONE_HUNDRED, MathContext.DECIMAL128)
                .divide(MONTHS_PER_YEAR, MathContext.DECIMAL128);

        BigDecimal remainingBalance = principal.setScale(2, RoundingMode.HALF_UP);
        BigDecimal zero = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        List<EmiScheduleRow> rows = new ArrayList<>(tenureMonths);

        for (int installment = 1; installment <= tenureMonths; installment++) {
            LocalDate dueDate = firstDueDate.plusMonths(installment - 1L);
            BigDecimal interest = remainingBalance
                    .multiply(monthlyRate, MathContext.DECIMAL128)
                    .setScale(2, RoundingMode.HALF_UP);

            BigDecimal principalPart;
            if (installment == tenureMonths) {
                principalPart = remainingBalance;
            } else {
                BigDecimal scheduledPrincipal = baseEmi.subtract(interest).setScale(2, RoundingMode.HALF_UP);
                if (scheduledPrincipal.compareTo(zero) < 0) {
                    principalPart = zero;
                } else {
                    principalPart = scheduledPrincipal.min(remainingBalance);
                }
            }

            BigDecimal emi = principalPart.add(interest).setScale(2, RoundingMode.HALF_UP);
            BigDecimal closingBalance = remainingBalance.subtract(principalPart).setScale(2, RoundingMode.HALF_UP);

            rows.add(new EmiScheduleRow(
                    installment,
                    dueDate,
                    principalPart,
                    interest,
                    emi,
                    closingBalance
            ));
            remainingBalance = closingBalance;
        }

        return rows;
    }
}
