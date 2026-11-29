package com.truedue.lms.monitoring.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "truedue.monitoring")
public record MonitoringProperties(
        String classificationCron,
        int chunkSize,
        Duration lockAtMostFor,
        Duration lockAtLeastFor
) {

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
    }
}
