package com.truedue.lms.common.ratelimit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Service;

/**
 * In-process Bucket4j token-bucket store backed by bounded Caffeine maps per bucket key.
 */
@Service
public class InMemoryRateLimiterService {

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofHours(1))
            .maximumSize(10_000L)
            .build();

    public RateLimitDecision tryConsume(String key, long capacity, Duration refillPeriod) {
        Bucket bucket = buckets.get(
                key,
                ignored -> Bucket.builder()
                        .addLimit(Bandwidth.builder()
                                .capacity(capacity)
                                .refillGreedy(capacity, refillPeriod)
                                .build())
                        .build()
        );
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            return new RateLimitDecision(true, probe.getRemainingTokens(), 0L);
        }
        long nanosToWait = probe.getNanosToWaitForRefill();
        long seconds = Math.max(1L, TimeUnit.NANOSECONDS.toSeconds(nanosToWait)
                + (nanosToWait % 1_000_000_000L > 0 ? 1L : 0L));
        return new RateLimitDecision(false, 0L, seconds);
    }

    public record RateLimitDecision(boolean allowed, long remainingTokens, long retryAfterSeconds) {
    }
}
