package com.truedue.lms.integration.mock;

import static org.assertj.core.api.Assertions.assertThat;

import com.truedue.lms.integration.KycService.KycApplicant;
import com.truedue.lms.integration.KycService.KycResult;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class MockKycServiceTest {

    @Test
    void verifyProducesIdenticalResultForRepeatedIdenticalInput() {
        MockKycService service = new MockKycService();
        KycApplicant firstInput = new KycApplicant(
                "Aarav Mehta",
                "aarav.mehta@truedue.test",
                "XXXX-XXXX-4321",
                LocalDate.of(1994, 5, 14)
        );
        KycApplicant normalizedEquivalent = new KycApplicant(
                " aarav mehta ",
                "AARAV.MEHTA@TRUEDUE.TEST",
                "xxxx-xxxx-4321",
                LocalDate.of(1994, 5, 14)
        );

        KycResult first = service.verify(firstInput);
        KycResult second = service.verify(firstInput);
        KycResult third = service.verify(normalizedEquivalent);

        assertThat(second).isEqualTo(first);
        assertThat(third).isEqualTo(first);
        assertThat(first.referenceId()).startsWith("MOCK-KYC-");
        assertThat(first.status()).isIn("VERIFIED", "REJECTED");
    }

    @Test
    void verifyDeterministicallyFlagsZeroSuffixAndSeparatesDistinctApplicants() {
        MockKycService service = new MockKycService(0L);
        KycResult flagged = service.verify(new KycApplicant(
                "Priya Nair",
                "priya@truedue.test",
                "XXXX-XXXX-0000",
                LocalDate.of(1991, 8, 22)
        ));
        KycResult other = service.verify(new KycApplicant(
                "Rohan Verma",
                "rohan@truedue.test",
                "XXXX-XXXX-7788",
                LocalDate.of(1989, 2, 10)
        ));

        assertThat(flagged.verified()).isFalse();
        assertThat(flagged.status()).isEqualTo("REJECTED");
        assertThat(flagged.referenceId()).isNotEqualTo(other.referenceId());
    }
}
