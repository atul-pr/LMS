package com.truedue.lms.ledger.controller;

import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.ledger.dto.LedgerEntryResponse;
import com.truedue.lms.ledger.dto.TrialBalanceResponse;
import com.truedue.lms.ledger.service.LedgerQueryService;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes General Ledger entry queries and Trial Balance verification for ADMIN and APPROVER users.
 */
@RestController
@RequestMapping("/api/ledger")
@PreAuthorize("hasAnyRole('ADMIN', 'APPROVER')")
@RequiredArgsConstructor
public class LedgerController {

    private final LedgerQueryService ledgerQueryService;

    @GetMapping("/trial-balance")
    public ResponseEntity<TrialBalanceResponse> getTrialBalance(
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to
    ) {
        return ResponseEntity.ok(ledgerQueryService.getTrialBalance(from, to));
    }

    @GetMapping("/entries")
    public ResponseEntity<PagedResponse<LedgerEntryResponse>> listEntries(
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String accountCode,
            @RequestParam(required = false) Long loanAccountId,
            @RequestParam(required = false) String transactionRef,
            @PageableDefault(size = 25, sort = {"entryTimestamp", "id"}, direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(
                ledgerQueryService.listEntries(from, to, accountCode, loanAccountId, transactionRef, pageable)
        );
    }
}
