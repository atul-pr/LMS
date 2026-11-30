package com.truedue.lms.common.ratelimit;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers rate-limit properties and wires {@link RateLimitingFilter} exclusively
 * into the Spring Security filter chain whenever {@link InMemoryRateLimiterService} is active.
 */
@Configuration
@ConditionalOnBean(InMemoryRateLimiterService.class)
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitConfig {

    @Bean
    public RateLimitingFilter rateLimitingFilter(
            InMemoryRateLimiterService rateLimiterService,
            RateLimitProperties properties,
            ObjectMapper objectMapper,
            Clock clock,
            ObjectProvider<MeterRegistry> meterRegistryProvider
    ) {
        return new RateLimitingFilter(
                rateLimiterService,
                properties,
                objectMapper,
                clock,
                meterRegistryProvider.getIfAvailable()
        );
    }

    @Bean
    public FilterRegistrationBean<RateLimitingFilter> rateLimitingFilterRegistration(
            RateLimitingFilter filter
    ) {
        FilterRegistrationBean<RateLimitingFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }
}
