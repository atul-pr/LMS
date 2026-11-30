package com.truedue.lms.loanaccount.controller;

import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.dto.KeysetPageResponse;
import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.loanaccount.dto.EmiScheduleItemResponse;
import com.truedue.lms.loanaccount.dto.ForeclosureQuoteResponse;
import com.truedue.lms.loanaccount.dto.LoanAccountResponse;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.loanaccount.service.LoanAccountService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes read endpoints for disbursed loan accounts and their EMI repayment schedules.
 */
@RestController
@RequestMapping("/api/loan-accounts")
@RequiredArgsConstructor
public class LoanAccountController {

    private final LoanAccountService loanAccountService;

    @GetMapping
    @PreAuthorize("hasAnyRole('CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN')")
    public ResponseEntity<PagedResponse<LoanAccountResponse>> listAccounts(
            @AuthenticationPrincipal AuthPrincipal principal,
            @RequestParam(required = false) LoanAccountStatus status,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(loanAccountService.listAccounts(principal, status, pageable));
    }

    @GetMapping("/cursor")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN')")
    public ResponseEntity<KeysetPageResponse<LoanAccountResponse>> listAccountsCursor(
            @AuthenticationPrincipal AuthPrincipal principal,
            @RequestParam(required = false) LoanAccountStatus status,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(
                loanAccountService.listAccountsCursor(principal, status, cursor, size)
        );
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN')")
    public ResponseEntity<LoanAccountResponse> getAccount(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return ResponseEntity.ok(loanAccountService.getAccount(id, principal));
    }

    @GetMapping("/{id}/schedule")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN')")
    public ResponseEntity<List<EmiScheduleItemResponse>> getSchedule(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return ResponseEntity.ok(loanAccountService.getSchedule(id, principal));
    }

    @GetMapping("/{id}/foreclosure-quote")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN')")
    public ResponseEntity<ForeclosureQuoteResponse> getForeclosureQuote(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return ResponseEntity.ok(loanAccountService.getForeclosureQuote(id, principal));
    }
}
