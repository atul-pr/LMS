package com.truedue.lms.loanaccount.controller;

import com.truedue.lms.loanaccount.dto.LoanAccountResponse;
import com.truedue.lms.loanaccount.dto.WriteOffLoanAccountRequest;
import com.truedue.lms.loanaccount.service.LoanAccountWriteOffService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/loan-accounts")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class LoanAccountWriteOffController {

    private final LoanAccountWriteOffService writeOffService;

    @PostMapping("/{id}/write-off")
    public ResponseEntity<LoanAccountResponse> writeOff(
            @PathVariable Long id,
            @Valid @RequestBody WriteOffLoanAccountRequest request
    ) {
        return ResponseEntity.ok(writeOffService.writeOff(id, request.reason()));
    }
}
