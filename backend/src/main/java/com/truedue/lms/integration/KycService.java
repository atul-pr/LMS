package com.truedue.lms.integration;

import java.time.LocalDate;

/**
 * External KYC verification contract for applicant identity screening.
 */
public interface KycService {

    KycResult verify(KycApplicant applicant);

    record KycApplicant(
            String fullName,
            String email,
            String nationalIdMasked,
            LocalDate dateOfBirth
    ) {
    }

    record KycResult(
            boolean verified,
            String status,
            String referenceId,
            String summary
    ) {
    }
}
