package com.rinkosh.lms.customer.controller;

import com.rinkosh.lms.auth.security.AuthPrincipal;
import com.rinkosh.lms.customer.dto.CreateCustomerProfileRequest;
import com.rinkosh.lms.customer.dto.CustomerProfileResponse;
import com.rinkosh.lms.customer.service.CustomerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/customers")
@RequiredArgsConstructor
public class CustomerController {

    private final CustomerService customerService;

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
    @PreAuthorize("hasAnyRole('CUSTOMER', 'LOAN_OFFICER', 'ADMIN')")
    public ResponseEntity<CustomerProfileResponse> getProfileById(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return ResponseEntity.ok(customerService.getProfileById(id, principal));
    }
}
