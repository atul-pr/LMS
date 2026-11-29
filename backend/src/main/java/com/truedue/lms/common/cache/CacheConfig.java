package com.truedue.lms.common.cache;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures TTL-bounded in-process Caffeine caches for loan products and rate configurations.
 */
@Configuration
@EnableCaching
@EnableConfigurationProperties(CacheProperties.class)
public class CacheConfig {

    public static final String LOAN_PRODUCTS_ACTIVE_CACHE = "loanProductsActive";
    public static final String LOAN_PRODUCT_BY_ID_CACHE = "loanProductById";
    public static final String LOAN_RATE_CONFIGS_CACHE = "loanRateConfigs";

    @Bean
    public CacheManager cacheManager(CacheProperties properties) {
        CaffeineCacheManager manager = new CaffeineCacheManager(
                LOAN_PRODUCTS_ACTIVE_CACHE,
                LOAN_PRODUCT_BY_ID_CACHE,
                LOAN_RATE_CONFIGS_CACHE
        );
        manager.setCaffeine(
                Caffeine.newBuilder()
                        .expireAfterWrite(properties.productTtl())
                        .maximumSize(properties.productMaxSize())
                        .recordStats()
        );
        return manager;
    }
}
