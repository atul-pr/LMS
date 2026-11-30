package com.truedue.lms.loanaccount.emi;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReducingBalanceEmiTest {

    private EmiCalculator emiCalculator;
    private ScheduleGenerator scheduleGenerator;

    @BeforeEach
    void setUp() {
        emiCalculator = new ReducingBalanceEmiCalculator();
        scheduleGenerator = new ReducingBalanceScheduleGenerator(emiCalculator);
    }

    @Test
    void standardLoanCalculatesReducingBalanceEmiAndSchedule() {
        BigDecimal principal = new BigDecimal("100000.00");
        BigDecimal annualRate = new BigDecimal("12.00");
        LocalDate firstDueDate = LocalDate.of(2026, 1, 5);

        BigDecimal emi = emiCalculator.calculate(principal, annualRate, 12);
        List<EmiScheduleRow> rows = scheduleGenerator.generate(principal, annualRate, 12, firstDueDate);

        assertThat(emi).isEqualByComparingTo("8884.88");
        assertThat(emi.scale()).isEqualTo(2);
        assertThat(rows).hasSize(12);

        EmiScheduleRow first = rows.get(0);
        assertThat(first.number()).isEqualTo(1);
        assertThat(first.dueDate()).isEqualTo(LocalDate.of(2026, 1, 5));
        assertThat(first.interest()).isEqualByComparingTo("1000.00");
        assertThat(first.principal()).isEqualByComparingTo("7884.88");
        assertThat(first.emi()).isEqualByComparingTo("8884.88");
        assertThat(first.closingBalance()).isEqualByComparingTo("92115.12");
        assertThat(rows.get(11).dueDate()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(rows).allSatisfy(row ->
                assertThat(row.emi()).isEqualByComparingTo(row.principal().add(row.interest())));
    }

    @Test
    void zeroInterestLoanSplitsPrincipalEvenly() {
        BigDecimal principal = new BigDecimal("12000.00");
        BigDecimal annualRate = BigDecimal.ZERO;
        LocalDate firstDueDate = LocalDate.of(2026, 2, 1);

        BigDecimal emi = emiCalculator.calculate(principal, annualRate, 6);
        List<EmiScheduleRow> rows = scheduleGenerator.generate(principal, annualRate, 6, firstDueDate);

        assertThat(emi).isEqualByComparingTo("2000.00");
        assertThat(rows).hasSize(6);
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.interest()).isEqualByComparingTo("0.00");
            assertThat(row.principal()).isEqualByComparingTo("2000.00");
            assertThat(row.emi()).isEqualByComparingTo("2000.00");
        });
        assertThat(rows.get(5).closingBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    void oneMonthTenurePaysFullPrincipalAndOneMonthInterest() {
        BigDecimal principal = new BigDecimal("10000.00");
        BigDecimal annualRate = new BigDecimal("12.00");
        LocalDate firstDueDate = LocalDate.of(2026, 3, 10);

        BigDecimal emi = emiCalculator.calculate(principal, annualRate, 1);
        List<EmiScheduleRow> rows = scheduleGenerator.generate(principal, annualRate, 1, firstDueDate);

        assertThat(emi).isEqualByComparingTo("10100.00");
        assertThat(rows).hasSize(1);
        EmiScheduleRow row = rows.get(0);
        assertThat(row.number()).isEqualTo(1);
        assertThat(row.dueDate()).isEqualTo(firstDueDate);
        assertThat(row.principal()).isEqualByComparingTo("10000.00");
        assertThat(row.interest()).isEqualByComparingTo("100.00");
        assertThat(row.emi()).isEqualByComparingTo("10100.00");
        assertThat(row.closingBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    void finalInstalmentAbsorbsRoundingSoClosingBalanceIsZero() {
        BigDecimal principal = new BigDecimal("10000.00");
        LocalDate firstDueDate = LocalDate.of(2026, 4, 15);

        List<EmiScheduleRow> zeroRateRows = scheduleGenerator.generate(
                principal, BigDecimal.ZERO, 3, firstDueDate);

        assertThat(zeroRateRows).hasSize(3);
        assertThat(zeroRateRows.get(0).principal()).isEqualByComparingTo("3333.33");
        assertThat(zeroRateRows.get(1).principal()).isEqualByComparingTo("3333.33");
        assertThat(zeroRateRows.get(2).principal()).isEqualByComparingTo("3333.34");
        assertThat(zeroRateRows.get(2).closingBalance()).isEqualByComparingTo("0.00");

        List<EmiScheduleRow> standardRows = scheduleGenerator.generate(
                new BigDecimal("100000.00"), new BigDecimal("12.00"), 12, firstDueDate);
        assertThat(standardRows.get(11).closingBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    void sumOfPrincipalPartsEqualsLoanAmount() {
        BigDecimal principal = new BigDecimal("10000.00");
        List<EmiScheduleRow> rows = scheduleGenerator.generate(
                principal, new BigDecimal("9.50"), 7, LocalDate.of(2026, 5, 1));

        BigDecimal totalPrincipal = rows.stream()
                .map(EmiScheduleRow::principal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        assertThat(totalPrincipal).isEqualByComparingTo(principal);
        assertThat(rows.get(rows.size() - 1).closingBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    void invalidInputsThrowIllegalArgumentException() {
        LocalDate due = LocalDate.of(2026, 6, 1);
        BigDecimal validPrincipal = new BigDecimal("5000.00");
        BigDecimal validRate = new BigDecimal("10.00");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> emiCalculator.calculate(null, validRate, 12))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> emiCalculator.calculate(BigDecimal.ZERO, validRate, 12))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> emiCalculator.calculate(validPrincipal, null, 12))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> emiCalculator.calculate(validPrincipal, new BigDecimal("-1.00"), 12))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> emiCalculator.calculate(validPrincipal, validRate, 0))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> scheduleGenerator.generate(validPrincipal, validRate, 12, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
