package com.truedue.lms.integration.mock;

import com.truedue.lms.integration.CreditScoreService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Service;

/**
 * Default deterministic credit scoring adapter used when no live bureau bean is configured.
 */
@Service
@ConditionalOnMissingBean(CreditScoreService.class)
public class MockCreditScoreService implements CreditScoreService {

    private static final int MIN_SCORE = 300;
    private static final int SCORE_SPAN = 601; // 300..900 inclusive

    private final long delayMillis;

    @Autowired
    public MockCreditScoreService() {
        this(StubSupport.DEFAULT_ARTIFICIAL_DELAY_MS);
    }

    MockCreditScoreService(long delayMillis) {
        this.delayMillis = delayMillis;
    }

    @Override
    public CreditScoreResult evaluate(CreditApplicant applicant) {
        StubSupport.pause(delayMillis);

        String incomeText = applicant.monthlyIncome() == null
                ? "0.00"
                : applicant.monthlyIncome().setScale(2, RoundingMode.HALF_EVEN).toPlainString();

        String canonical = String.join("|",
                StubSupport.normalizeText(applicant.fullName()),
                StubSupport.normalizeText(applicant.nationalIdMasked()),
                String.valueOf(applicant.dateOfBirth()),
                incomeText
        );
        byte[] digest = StubSupport.sha256(canonical);

        int score = MIN_SCORE + (StubSupport.unsignedInt(digest, 0) % SCORE_SPAN);
        String riskBand = classifyRiskBand(score);
        String referenceId = "MOCK-BUR-" + StubSupport.hexPrefix(digest, 6);

        return new CreditScoreResult(score, riskBand, referenceId);
    }

    private String classifyRiskBand(int score) {
        if (score >= 750) {
            return "LOW";
        }
        if (score >= 650) {
            return "MEDIUM";
        }
        if (score >= 550) {
            return "ELEVATED";
        }
        return "HIGH";
    }
}
