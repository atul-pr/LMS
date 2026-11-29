package com.truedue.lms.integration;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * External credit bureau scoring contract returning a score in [300, 900].
 */
public interface CreditScoreService {

    CreditScoreResult evaluate(CreditApplicant applicant);

    record CreditApplicant(
            String fullName,
            String nationalIdMasked,
            LocalDate dateOfBirth,
            BigDecimal monthlyIncome
    ) {
    }

    record CreditScoreResult(
            int score,
            String riskBand,
            String referenceId
    ) {
    }
}
