package com.truedue.lms.integration.mock;

import static org.assertj.core.api.Assertions.assertThat;

import com.truedue.lms.integration.CreditScoreService.CreditApplicant;
import com.truedue.lms.integration.CreditScoreService.CreditScoreResult;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class MockCreditScoreServiceTest {

    @Test
    void evaluateProducesStableScoreInValidRangeForEquivalentInputs() {
        MockCreditScoreService service = new MockCreditScoreService();
        CreditApplicant firstInput = new CreditApplicant(
                "Aarav Mehta",
                "XXXX-XXXX-4321",
                LocalDate.of(1994, 5, 14),
                new BigDecimal("75000")
        );
        CreditApplicant equivalentInput = new CreditApplicant(
                " aarav mehta ",
                "xxxx-xxxx-4321",
                LocalDate.of(1994, 5, 14),
                new BigDecimal("75000.00")
        );

        CreditScoreResult first = service.evaluate(firstInput);
        CreditScoreResult second = service.evaluate(firstInput);
        CreditScoreResult third = service.evaluate(equivalentInput);

        assertThat(second).isEqualTo(first);
        assertThat(third).isEqualTo(first);
        assertThat(first.score()).isBetween(300, 900);
        assertThat(first.riskBand()).isIn("LOW", "MEDIUM", "ELEVATED", "HIGH");
        assertThat(first.referenceId()).startsWith("MOCK-BUR-");
    }

    @Test
    void evaluateProducesDistinctResultsForDifferentApplicants() {
        MockCreditScoreService service = new MockCreditScoreService(0L);
        CreditScoreResult first = service.evaluate(new CreditApplicant(
                "Aarav Mehta",
                "XXXX-XXXX-4321",
                LocalDate.of(1994, 5, 14),
                new BigDecimal("75000.00")
        ));
        CreditScoreResult second = service.evaluate(new CreditApplicant(
                "Meera Iyer",
                "XXXX-XXXX-9988",
                LocalDate.of(1990, 11, 3),
                new BigDecimal("140000.00")
        ));

        assertThat(first.score()).isBetween(300, 900);
        assertThat(second.score()).isBetween(300, 900);
        assertThat(first.referenceId()).isNotEqualTo(second.referenceId());
    }
}
