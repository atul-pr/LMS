package com.truedue.lms.origination.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.common.exception.ConflictException;
import com.truedue.lms.common.exception.NotFoundException;
import com.truedue.lms.origination.dto.CreateLoanProductRequest;
import com.truedue.lms.origination.dto.LoanProductResponse;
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
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class LoanProductServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-11-29T12:00:00Z");

    @Mock
    private LoanProductRepository loanProductRepository;

    private LoanProductService loanProductService;

    @BeforeEach
    void setUp() {
        loanProductService = new LoanProductService(
                loanProductRepository,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );
    }

    @Test
    void listActiveProductsMapsActiveCatalogOrderedByName() {
        LoanProduct personal = buildProduct(1L, "PL-STD", "Personal Loan Standard", LoanProductStatus.ACTIVE);
        LoanProduct sme = buildProduct(2L, "SME-WC", "SME Working Capital", LoanProductStatus.ACTIVE);
        when(loanProductRepository.findAllByStatusOrderByNameAsc(LoanProductStatus.ACTIVE))
                .thenReturn(List.of(personal, sme));

        List<LoanProductResponse> results = loanProductService.listActiveProducts();

        assertThat(results).hasSize(2);
        assertThat(results.get(0).code()).isEqualTo("PL-STD");
        assertThat(results.get(0).minAmount()).isEqualByComparingTo("10000.00");
        assertThat(results.get(0).interestRate()).isEqualByComparingTo("12.5000");
        assertThat(results.get(0).status()).isEqualTo("ACTIVE");
        assertThat(results.get(1).code()).isEqualTo("SME-WC");
    }

    @Test
    void getActiveProductReturnsMappedDtoWhenFound() {
        LoanProduct personal = buildProduct(1L, "PL-STD", "Personal Loan Standard", LoanProductStatus.ACTIVE);
        when(loanProductRepository.findByIdAndStatus(1L, LoanProductStatus.ACTIVE))
                .thenReturn(Optional.of(personal));

        LoanProductResponse result = loanProductService.getActiveProduct(1L);

        assertThat(result.id()).isEqualTo(1L);
        assertThat(result.code()).isEqualTo("PL-STD");
        assertThat(result.minTenureMonths()).isEqualTo(6);
        assertThat(result.maxTenureMonths()).isEqualTo(60);
    }

    @Test
    void getActiveProductThrowsNotFoundWhenMissingOrInactive() {
        when(loanProductRepository.findByIdAndStatus(99L, LoanProductStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> loanProductService.getActiveProduct(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void listsAllProductsAndCreatesNewActiveProductWithRangeValidation() {
        LoanProduct active = buildProduct(1L, "PL-STD", "Personal Loan Standard", LoanProductStatus.ACTIVE);
        LoanProduct inactive = buildProduct(2L, "OLD-01", "Legacy Loan", LoanProductStatus.INACTIVE);
        when(loanProductRepository.findAllByOrderByNameAsc()).thenReturn(List.of(inactive, active));

        List<LoanProductResponse> all = loanProductService.listAllProducts();
        assertThat(all).hasSize(2);
        assertThat(all.get(0).status()).isEqualTo("INACTIVE");

        CreateLoanProductRequest invalidAmountRange = new CreateLoanProductRequest(
                "EDU-01", "Education Loan", new BigDecimal("50000.00"), new BigDecimal("10000.00"),
                new BigDecimal("10.0000"), new BigDecimal("1.0000"), 6, 36
        );
        assertThatThrownBy(() -> loanProductService.createProduct(invalidAmountRange))
                .isInstanceOf(BadRequestException.class);

        CreateLoanProductRequest validReq = new CreateLoanProductRequest(
                "edu-01", "Education Loan", new BigDecimal("10000.00"), new BigDecimal("250000.00"),
                new BigDecimal("10.5000"), new BigDecimal("1.0000"), 6, 48
        );
        when(loanProductRepository.existsByCodeIgnoreCase("EDU-01")).thenReturn(false);
        when(loanProductRepository.save(any(LoanProduct.class))).thenAnswer(inv -> {
            LoanProduct saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 10L);
            return saved;
        });

        LoanProductResponse created = loanProductService.createProduct(validReq);
        assertThat(created.id()).isEqualTo(10L);
        assertThat(created.code()).isEqualTo("EDU-01");
        assertThat(created.status()).isEqualTo("ACTIVE");

        when(loanProductRepository.existsByCodeIgnoreCase("EDU-01")).thenReturn(true);
        assertThatThrownBy(() -> loanProductService.createProduct(validReq))
                .isInstanceOf(ConflictException.class);
    }

    private LoanProduct buildProduct(Long id, String code, String name, LoanProductStatus status) {
        LoanProduct product = new LoanProduct(
                code,
                name,
                new BigDecimal("10000.00"),
                new BigDecimal("500000.00"),
                new BigDecimal("12.5000"),
                new BigDecimal("1.5000"),
                6,
                60,
                status,
                FIXED_NOW
        );
        ReflectionTestUtils.setField(product, "id", id);
        return product;
    }
}
