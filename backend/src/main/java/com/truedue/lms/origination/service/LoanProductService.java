package com.truedue.lms.origination.service;

import com.truedue.lms.common.cache.CacheConfig;
import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.common.exception.ConflictException;
import com.truedue.lms.common.exception.NotFoundException;
import com.truedue.lms.origination.dto.CreateLoanProductRequest;
import com.truedue.lms.origination.dto.LoanProductResponse;
import com.truedue.lms.origination.dto.ProductRateConfigResponse;
import com.truedue.lms.origination.dto.UpdateProductRateRequest;
import com.truedue.lms.origination.entity.LoanProduct;
import com.truedue.lms.origination.entity.LoanProductStatus;
import com.truedue.lms.origination.repository.LoanProductRepository;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class LoanProductService {

    private final LoanProductRepository loanProductRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheConfig.LOAN_PRODUCTS_ACTIVE_CACHE, key = "'all'")
    public List<LoanProductResponse> listActiveProducts() {
        return loanProductRepository.findAllByStatusOrderByNameAsc(LoanProductStatus.ACTIVE)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<LoanProductResponse> listAllProducts() {
        return loanProductRepository.findAllByOrderByNameAsc()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.LOAN_PRODUCTS_ACTIVE_CACHE, allEntries = true)
    public LoanProductResponse createProduct(CreateLoanProductRequest request) {
        if (request.maxAmount().compareTo(request.minAmount()) < 0) {
            throw new BadRequestException(
                    "INVALID_PRODUCT_RANGE",
                    "Maximum amount must be greater than or equal to minimum amount"
            );
        }
        if (request.maxTenureMonths() < request.minTenureMonths()) {
            throw new BadRequestException(
                    "INVALID_PRODUCT_RANGE",
                    "Maximum tenure must be greater than or equal to minimum tenure"
            );
        }

        String normalizedCode = request.code().trim().toUpperCase();
        if (loanProductRepository.existsByCodeIgnoreCase(normalizedCode)) {
            throw new ConflictException(
                    "PRODUCT_CODE_EXISTS",
                    "Loan product code already exists: " + normalizedCode
            );
        }

        LoanProduct product = new LoanProduct(
                normalizedCode,
                request.name().trim(),
                request.minAmount().setScale(2, RoundingMode.HALF_UP),
                request.maxAmount().setScale(2, RoundingMode.HALF_UP),
                request.interestRate().setScale(4, RoundingMode.HALF_UP),
                request.processingFeeRate().setScale(4, RoundingMode.HALF_UP),
                request.minTenureMonths(),
                request.maxTenureMonths(),
                LoanProductStatus.ACTIVE,
                Instant.now(clock)
        );
        return toResponse(loanProductRepository.save(product));
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheConfig.LOAN_PRODUCT_BY_ID_CACHE, key = "#id")
    public LoanProductResponse getActiveProduct(Long id) {
        LoanProduct product = loanProductRepository.findByIdAndStatus(id, LoanProductStatus.ACTIVE)
                .orElseThrow(() -> new NotFoundException("Active loan product not found: " + id));
        return toResponse(product);
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheConfig.LOAN_RATE_CONFIGS_CACHE, key = "#id")
    public ProductRateConfigResponse getRateConfig(Long id) {
        LoanProduct product = loanProductRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Loan product not found: " + id));
        return toRateResponse(product);
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.LOAN_PRODUCTS_ACTIVE_CACHE, allEntries = true),
            @CacheEvict(cacheNames = CacheConfig.LOAN_PRODUCT_BY_ID_CACHE, key = "#id"),
            @CacheEvict(cacheNames = CacheConfig.LOAN_RATE_CONFIGS_CACHE, key = "#id")
    })
    public LoanProductResponse updateProductRates(Long id, UpdateProductRateRequest request) {
        LoanProduct product = loanProductRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Loan product not found: " + id));
        product.updateRates(
                request.interestRate(),
                request.processingFeeRate(),
                request.status(),
                Instant.now(clock)
        );
        return toResponse(loanProductRepository.save(product));
    }

    private ProductRateConfigResponse toRateResponse(LoanProduct product) {
        return new ProductRateConfigResponse(
                product.getId(),
                product.getCode(),
                product.getInterestRate(),
                product.getProcessingFeeRate(),
                product.getStatus().name()
        );
    }

    private LoanProductResponse toResponse(LoanProduct product) {
        return new LoanProductResponse(
                product.getId(),
                product.getCode(),
                product.getName(),
                product.getMinAmount(),
                product.getMaxAmount(),
                product.getInterestRate(),
                product.getProcessingFeeRate(),
                product.getMinTenureMonths(),
                product.getMaxTenureMonths(),
                product.getStatus().name()
        );
    }
}
