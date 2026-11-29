package com.truedue.lms.integration;

import com.truedue.lms.integration.mock.MockCreditScoreService;
import com.truedue.lms.integration.mock.MockKycService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers deterministic mock integration adapters by default unless disabled via property.
 */
@Configuration
@ConditionalOnProperty(name = "truedue.integration.mode", havingValue = "mock", matchIfMissing = true)
public class IntegrationConfig {

    @Bean
    public KycService kycService() {
        return new MockKycService();
    }

    @Bean
    public CreditScoreService creditScoreService() {
        return new MockCreditScoreService();
    }
}
