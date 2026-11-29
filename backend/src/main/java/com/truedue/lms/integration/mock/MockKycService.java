package com.truedue.lms.integration.mock;

import com.truedue.lms.integration.KycService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Service;

/**
 * Default deterministic KYC adapter used when no live KYC provider bean is configured.
 */
@Service
@ConditionalOnMissingBean(KycService.class)
public class MockKycService implements KycService {

    private final long delayMillis;

    @Autowired
    public MockKycService() {
        this(StubSupport.DEFAULT_ARTIFICIAL_DELAY_MS);
    }

    MockKycService(long delayMillis) {
        this.delayMillis = delayMillis;
    }

    @Override
    public KycResult verify(KycApplicant applicant) {
        StubSupport.pause(delayMillis);

        String canonical = String.join("|",
                StubSupport.normalizeText(applicant.fullName()),
                StubSupport.normalizeText(applicant.email()),
                StubSupport.normalizeText(applicant.nationalIdMasked()),
                String.valueOf(applicant.dateOfBirth())
        );
        byte[] digest = StubSupport.sha256(canonical);
        String referenceId = "MOCK-KYC-" + StubSupport.hexPrefix(digest, 6);

        boolean rejectedBySuffix = StubSupport.normalizeText(applicant.nationalIdMasked()).endsWith("0000");
        boolean rejectedByHash = (digest[0] & 0xFF) % 10 == 0;
        boolean verified = !(rejectedBySuffix || rejectedByHash);

        return new KycResult(
                verified,
                verified ? "VERIFIED" : "REJECTED",
                referenceId,
                verified ? "Mock KYC identity verification passed" : "Mock KYC flagged applicant for manual review"
        );
    }
}
