package com.truedue.lms.common.cache;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "truedue.cache")
public record CacheProperties(
        Duration productTtl,
        long productMaxSize
) {

    public CacheProperties {
        if (productTtl == null || productTtl.isNegative() || productTtl.isZero()) {
            productTtl = Duration.ofMinutes(10);
        }
        if (productMaxSize <= 0) {
            productMaxSize = 200L;
        }
    }
}
