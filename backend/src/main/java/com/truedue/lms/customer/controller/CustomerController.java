package com.truedue.lms.customer.controller;

import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.customer.dto.CreateCustomerProfileRequest;
import com.truedue.lms.customer.dto.CustomerProfileResponse;
import com.truedue.lms.customer.entity.KycStatus;
import com.truedue.lms.customer.service.CustomerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/customers")
@RequiredArgsConstructor
public class CustomerController {

    private final CustomerService customerService;

    @GetMapping
    @PreAuthorize("hasAnyRole('LOAN_OFFICER', 'APPROVER', 'ADMIN')")
    public ResponseEntity<PagedResponse<CustomerProfileResponse>> listCustomers(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) KycStatus kycStatus,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(customerService.listCustomers(q, kycStatus, pageable));
    }

    @PostMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<CustomerProfileResponse> createOwnProfile(
            @AuthenticationPrincipal AuthPrincipal principal,
            @Valid @RequestBody CreateCustomerProfileRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(customerService.createOwnProfile(principal, request));
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<CustomerProfileResponse> getOwnProfile(@AuthenticationPrincipal AuthPrincipal principal) {
        return ResponseEntity.ok(customerService.getOwnProfile(principal));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN')")
    public ResponseEntity<CustomerProfileResponse> getProfileById(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return ResponseEntity.ok(customerService.getProfileById(id, principal));
    }
}
