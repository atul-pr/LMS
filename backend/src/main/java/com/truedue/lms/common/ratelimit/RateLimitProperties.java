package com.truedue.lms.common.ratelimit;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "truedue.rate-limit")
public record RateLimitProperties(
        long loginCapacity,
        Duration loginRefillPeriod,
        long repaymentCapacity,
        Duration repaymentRefillPeriod
) {

    public RateLimitProperties {
        if (loginCapacity <= 0) {
            loginCapacity = 10L;
        }
        if (loginRefillPeriod == null || loginRefillPeriod.isNegative() || loginRefillPeriod.isZero()) {
            loginRefillPeriod = Duration.ofMinutes(1);
        }
        if (repaymentCapacity <= 0) {
            repaymentCapacity = 20L;
        }
        if (repaymentRefillPeriod == null || repaymentRefillPeriod.isNegative() || repaymentRefillPeriod.isZero()) {
            repaymentRefillPeriod = Duration.ofMinutes(1);
        }
    }
}
