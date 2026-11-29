package com.truedue.lms.common.seed;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Dev-only runner triggered explicitly via {@code truedue.dev.perf-seed.enabled=true}
 * to populate 100k loan accounts and ~1M EMI schedule rows.
 */
@Component
@Profile("dev")
@ConditionalOnProperty(name = "truedue.dev.perf-seed.enabled", havingValue = "true")
@RequiredArgsConstructor
public class PerformanceSeedRunner implements ApplicationRunner {

    private final PerformanceSeedService performanceSeedService;
    private final ConfigurableApplicationContext context;

    @Value("${truedue.dev.perf-seed.account-count:100000}")
    private int accountCount;

    @Value("${truedue.dev.perf-seed.installments-per-account:10}")
    private int installmentsPerAccount;

    @Value("${truedue.dev.perf-seed.close-after-seed:false}")
    private boolean closeAfterSeed;

    @Override
    public void run(ApplicationArguments args) {
        performanceSeedService.seedDataset(accountCount, installmentsPerAccount);
        if (closeAfterSeed) {
            int exitCode = SpringApplication.exit(context, () -> 0);
            System.exit(exitCode);
        }
    }
}
