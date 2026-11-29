package com.truedue.lms.loanaccount.controller;

import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.loanaccount.dto.CreateRepaymentRequest;
import com.truedue.lms.loanaccount.dto.RepaymentResponse;
import com.truedue.lms.loanaccount.service.RepaymentService;
import com.truedue.lms.loanaccount.service.RepaymentService.RepaymentResult;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes idempotent repayment posting for active loan accounts.
 */
@RestController
@RequestMapping("/api/loan-accounts")
@RequiredArgsConstructor
public class RepaymentController {

    private final RepaymentService repaymentService;

    @PostMapping("/{id}/repayments")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN')")
    public ResponseEntity<RepaymentResponse> recordRepayment(
            @PathVariable Long id,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateRepaymentRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        RepaymentResult result = repaymentService.recordRepayment(id, idempotencyKey, request, principal);
        return ResponseEntity.status(result.statusCode()).body(result.response());
    }
}
