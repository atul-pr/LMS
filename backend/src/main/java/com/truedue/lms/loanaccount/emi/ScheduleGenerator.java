package com.truedue.lms.loanaccount.emi;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Generates monthly reducing-balance repayment rows starting from firstDueDate.
 */
public interface ScheduleGenerator {

    List<EmiScheduleRow> generate(
            BigDecimal principal,
            BigDecimal annualRatePercent,
            int tenureMonths,
            LocalDate firstDueDate
    );
}
