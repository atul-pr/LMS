package com.truedue.lms.origination.service;

import com.truedue.lms.common.exception.NotFoundException;
import com.truedue.lms.origination.dto.LoanProductResponse;
import com.truedue.lms.origination.entity.LoanProduct;
import com.truedue.lms.origination.entity.LoanProductStatus;
import com.truedue.lms.origination.repository.LoanProductRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class LoanProductService {

    private final LoanProductRepository loanProductRepository;

    @Transactional(readOnly = true)
    public List<LoanProductResponse> listActiveProducts() {
        return loanProductRepository.findAllByStatusOrderByNameAsc(LoanProductStatus.ACTIVE)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public LoanProductResponse getActiveProduct(Long id) {
        LoanProduct product = loanProductRepository.findByIdAndStatus(id, LoanProductStatus.ACTIVE)
                .orElseThrow(() -> new NotFoundException("Active loan product not found: " + id));
        return toResponse(product);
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
