package com.truedue.lms.loanaccount.emi;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Reducing-balance amortization schedule generator stub using BigDecimal only and HALF_UP (2 decimals).
 */
@Component
@RequiredArgsConstructor
public class ReducingBalanceScheduleGenerator implements ScheduleGenerator {

    private final EmiCalculator emiCalculator;

    @Override
    public List<EmiScheduleRow> generate(
            BigDecimal principal,
            BigDecimal annualRatePercent,
            int tenureMonths,
            LocalDate firstDueDate
    ) {
        // TODO: Calculate base EMI via emiCalculator.calculate(principal, annualRatePercent, tenureMonths).
        // TODO: Compute monthlyRate = annualRatePercent / 100 / 12 using BigDecimal.
        // TODO: For each instalment i from 1 to tenureMonths:
        //       - dueDate = firstDueDate.plusMonths(i - 1)
        //       - interest = balance * monthlyRate rounded HALF_UP to 2 decimals
        //       - if final instalment (i == tenureMonths): principalPart = remaining balance, emi = principalPart + interest
        //         else: principalPart = min(baseEmi - interest, balance), emi = principalPart + interest
        //       - closingBalance = balance - principalPart (exactly 0.00 on final instalment)
        throw new UnsupportedOperationException("TODO: implement ReducingBalanceScheduleGenerator.generate");
    }
}
