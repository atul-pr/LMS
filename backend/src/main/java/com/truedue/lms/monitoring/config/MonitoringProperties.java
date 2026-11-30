package com.truedue.lms.monitoring.config;

import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

@ConfigurationProperties(prefix = "truedue.monitoring")
public record MonitoringProperties(
        String classificationCron,
        int chunkSize,
        Duration lockAtMostFor,
        Duration lockAtLeastFor,
        BigDecimal penaltyAnnualRatePercent
) {

    public MonitoringProperties(
            String classificationCron,
            int chunkSize,
            Duration lockAtMostFor,
            Duration lockAtLeastFor
    ) {
        this(classificationCron, chunkSize, lockAtMostFor, lockAtLeastFor, new BigDecimal("18.0000"));
    }

    @ConstructorBinding
    public MonitoringProperties {
        if (classificationCron == null || classificationCron.isBlank()) {
            classificationCron = "0 30 0 * * *";
        }
        if (chunkSize <= 0) {
            chunkSize = 1000;
        }
        if (lockAtMostFor == null) {
            lockAtMostFor = Duration.ofMinutes(30);
        }
        if (lockAtLeastFor == null) {
            lockAtLeastFor = Duration.ofMinutes(1);
        }
        if (penaltyAnnualRatePercent == null || penaltyAnnualRatePercent.compareTo(BigDecimal.ZERO) < 0) {
            penaltyAnnualRatePercent = new BigDecimal("18.0000");
        }
    }
}
