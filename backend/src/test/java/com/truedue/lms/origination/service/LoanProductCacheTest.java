package com.truedue.lms.origination.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.truedue.lms.common.cache.CacheConfig;
import com.truedue.lms.origination.dto.LoanProductResponse;
import com.truedue.lms.origination.dto.ProductRateConfigResponse;
import com.truedue.lms.origination.dto.UpdateProductRateRequest;
import com.truedue.lms.origination.entity.LoanProduct;
import com.truedue.lms.origination.entity.LoanProductStatus;
import com.truedue.lms.origination.repository.LoanProductRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.util.ReflectionTestUtils;

@SpringJUnitConfig(classes = {LoanProductCacheTest.Config.class, CacheConfig.class})
@TestPropertySource(properties = {
        "truedue.cache.product-ttl=PT10M",
        "truedue.cache.product-max-size=100"
})
class LoanProductCacheTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-11-29T12:00:00Z");

    @Autowired
    private LoanProductService loanProductService;

    @Autowired
    private LoanProductRepository loanProductRepository;

    @Autowired
    private CacheManager cacheManager;

    @BeforeEach
    void clearCachesAndMocks() {
        reset(loanProductRepository);
        cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).clear());
    }

    @Test
    void cachesProductsAndRatesOnReadAndEvictsOnProductUpdate() {
        LoanProduct product = buildProduct(1L, new BigDecimal("12.5000"), new BigDecimal("1.5000"));
        when(loanProductRepository.findAllByStatusOrderByNameAsc(LoanProductStatus.ACTIVE))
                .thenReturn(List.of(product));
        when(loanProductRepository.findByIdAndStatus(1L, LoanProductStatus.ACTIVE))
                .thenReturn(Optional.of(product));
        when(loanProductRepository.findById(1L)).thenReturn(Optional.of(product));
        when(loanProductRepository.save(product)).thenReturn(product);

        // 1st read hits repository, 2nd read hits Caffeine cache
        List<LoanProductResponse> firstList = loanProductService.listActiveProducts();
        List<LoanProductResponse> secondList = loanProductService.listActiveProducts();
        assertThat(firstList).hasSize(1);
        assertThat(secondList).hasSize(1);
        verify(loanProductRepository, times(1))
                .findAllByStatusOrderByNameAsc(LoanProductStatus.ACTIVE);

        LoanProductResponse firstGet = loanProductService.getActiveProduct(1L);
        LoanProductResponse secondGet = loanProductService.getActiveProduct(1L);
        assertThat(firstGet.interestRate()).isEqualByComparingTo("12.5000");
        assertThat(secondGet.interestRate()).isEqualByComparingTo("12.5000");
        verify(loanProductRepository, times(1)).findByIdAndStatus(1L, LoanProductStatus.ACTIVE);

        ProductRateConfigResponse firstRate = loanProductService.getRateConfig(1L);
        ProductRateConfigResponse secondRate = loanProductService.getRateConfig(1L);
        assertThat(firstRate.processingFeeRate()).isEqualByComparingTo("1.5000");
        assertThat(secondRate.processingFeeRate()).isEqualByComparingTo("1.5000");
        verify(loanProductRepository, times(1)).findById(1L);

        // Updating rates evicts all product caches
        loanProductService.updateProductRates(
                1L,
                new UpdateProductRateRequest(
                        new BigDecimal("11.2500"),
                        new BigDecimal("1.0000"),
                        LoanProductStatus.ACTIVE
                )
        );

        // Subsequent reads re-query repository cleanly and observe the updated values
        loanProductService.listActiveProducts();
        verify(loanProductRepository, times(2))
                .findAllByStatusOrderByNameAsc(LoanProductStatus.ACTIVE);

        LoanProductResponse refreshedProduct = loanProductService.getActiveProduct(1L);
        assertThat(refreshedProduct.interestRate()).isEqualByComparingTo("11.2500");
        verify(loanProductRepository, times(2)).findByIdAndStatus(1L, LoanProductStatus.ACTIVE);

        ProductRateConfigResponse refreshedRate = loanProductService.getRateConfig(1L);
        assertThat(refreshedRate.interestRate()).isEqualByComparingTo("11.2500");
        assertThat(refreshedRate.processingFeeRate()).isEqualByComparingTo("1.0000");
        // findById called once for initial getRateConfig, once inside updateProductRates, once after eviction
        verify(loanProductRepository, times(3)).findById(1L);
    }

    private LoanProduct buildProduct(Long id, BigDecimal rate, BigDecimal fee) {
        LoanProduct product = new LoanProduct(
                "PL-STD",
                "Personal Loan Standard",
                new BigDecimal("10000.00"),
                new BigDecimal("500000.00"),
                rate,
                fee,
                6,
                60,
                LoanProductStatus.ACTIVE,
                FIXED_NOW
        );
        ReflectionTestUtils.setField(product, "id", id);
        return product;
    }

    @Configuration
    static class Config {

        @Bean
        LoanProductRepository loanProductRepository() {
            return mock(LoanProductRepository.class);
        }

        @Bean
        Clock clock() {
            return Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        }

        @Bean
        LoanProductService loanProductService(LoanProductRepository repository, Clock clock) {
            return new LoanProductService(repository, clock);
        }
    }
}
