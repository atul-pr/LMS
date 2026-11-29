package com.truedue.lms.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.truedue.lms.integration.mock.MockCreditScoreService;
import com.truedue.lms.integration.mock.MockKycService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

class IntegrationConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(IntegrationConfig.class);

    @Test
    void registersMockAdaptersByDefault() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(KycService.class);
            assertThat(context.getBean(KycService.class)).isInstanceOf(MockKycService.class);
            assertThat(context).hasSingleBean(CreditScoreService.class);
            assertThat(context.getBean(CreditScoreService.class)).isInstanceOf(MockCreditScoreService.class);
        });
    }

    @Test
    void backsOffWhenLiveModeConfigured() {
        contextRunner
                .withPropertyValues("truedue.integration.mode=live")
                .withUserConfiguration(CustomBeansConfig.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(KycService.class);
                    assertThat(context.getBean(KycService.class)).isNotInstanceOf(MockKycService.class);
                    assertThat(context).hasSingleBean(CreditScoreService.class);
                    assertThat(context.getBean(CreditScoreService.class)).isNotInstanceOf(MockCreditScoreService.class);
                });
    }

    @Configuration
    static class CustomBeansConfig {

        @Bean
        KycService customKycService() {
            return applicant -> new KycService.KycResult(true, "VERIFIED", "LIVE-1", "Custom");
        }

        @Bean
        CreditScoreService customCreditScoreService() {
            return applicant -> new CreditScoreService.CreditScoreResult(800, "LOW", "LIVE-2");
        }
    }
}
