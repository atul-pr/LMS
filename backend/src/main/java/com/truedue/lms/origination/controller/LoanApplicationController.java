package com.truedue.lms.origination.controller;

import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.origination.dto.CreateLoanApplicationDraftRequest;
import com.truedue.lms.origination.dto.LoanApplicationResponse;
import com.truedue.lms.origination.dto.RejectLoanApplicationRequest;
import com.truedue.lms.origination.dto.UpdateLoanApplicationDraftRequest;
import com.truedue.lms.origination.service.LoanApplicationService;
import com.truedue.lms.origination.statemachine.LoanStatus;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for draft creation, editing, submission, and scoped queries of loan applications.
 */
@RestController
@RequestMapping("/api/loan-applications")
@RequiredArgsConstructor
public class LoanApplicationController {

    private final LoanApplicationService loanApplicationService;

    @PostMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<LoanApplicationResponse> createDraft(
            @AuthenticationPrincipal AuthPrincipal principal,
            @Valid @RequestBody CreateLoanApplicationDraftRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(loanApplicationService.createDraft(principal, request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<LoanApplicationResponse> updateDraft(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal,
            @Valid @RequestBody UpdateLoanApplicationDraftRequest request
    ) {
        return ResponseEntity.ok(loanApplicationService.updateDraft(id, principal, request));
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<LoanApplicationResponse> submit(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return ResponseEntity.ok(loanApplicationService.submit(id, principal));
    }

    @PostMapping("/{id}/start-review")
    @PreAuthorize("hasRole('LOAN_OFFICER')")
    public ResponseEntity<LoanApplicationResponse> startReview(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return ResponseEntity.ok(loanApplicationService.startReview(id, principal));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasRole('APPROVER')")
    public ResponseEntity<LoanApplicationResponse> approve(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return ResponseEntity.ok(loanApplicationService.approve(id, principal));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasRole('APPROVER')")
    public ResponseEntity<LoanApplicationResponse> reject(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal,
            @Valid @RequestBody RejectLoanApplicationRequest request
    ) {
        return ResponseEntity.ok(loanApplicationService.reject(id, principal, request.reason()));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN')")
    public ResponseEntity<LoanApplicationResponse> getById(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return ResponseEntity.ok(loanApplicationService.getById(id, principal));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN')")
    public ResponseEntity<PagedResponse<LoanApplicationResponse>> list(
            @AuthenticationPrincipal AuthPrincipal principal,
            @RequestParam(required = false) LoanStatus status,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(loanApplicationService.list(principal, status, pageable));
    }
}
