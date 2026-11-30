package com.truedue.lms.origination.controller;

import com.truedue.lms.origination.dto.CreateLoanProductRequest;
import com.truedue.lms.origination.dto.LoanProductResponse;
import com.truedue.lms.origination.dto.ProductRateConfigResponse;
import com.truedue.lms.origination.dto.UpdateProductRateRequest;
import com.truedue.lms.origination.service.LoanProductService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/loan-products")
@RequiredArgsConstructor
public class LoanProductController {

    private final LoanProductService loanProductService;

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<LoanProductResponse>> listActiveProducts() {
        return ResponseEntity.ok(loanProductService.listActiveProducts());
    }

    @GetMapping("/all")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<LoanProductResponse>> listAllProducts() {
        return ResponseEntity.ok(loanProductService.listAllProducts());
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<LoanProductResponse> createProduct(
            @Valid @RequestBody CreateLoanProductRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(loanProductService.createProduct(request));
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<LoanProductResponse> getActiveProduct(@PathVariable Long id) {
        return ResponseEntity.ok(loanProductService.getActiveProduct(id));
    }

    @GetMapping("/{id}/rate-config")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ProductRateConfigResponse> getRateConfig(@PathVariable Long id) {
        return ResponseEntity.ok(loanProductService.getRateConfig(id));
    }

    @PatchMapping("/{id}/rates")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<LoanProductResponse> updateProductRates(
            @PathVariable Long id,
            @Valid @RequestBody UpdateProductRateRequest request
    ) {
        return ResponseEntity.ok(loanProductService.updateProductRates(id, request));
    }
}
