package com.truedue.lms.loanaccount.controller;

import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.pdf.PdfDocumentSupport;
import com.truedue.lms.loanaccount.dto.RepaymentResponse;
import com.truedue.lms.loanaccount.service.LoanDocumentService;
import com.truedue.lms.loanaccount.service.LoanDocumentService.PdfFile;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes repayment transaction history, PDF repayment receipts, and PDF statements of account.
 */
@RestController
@RequestMapping("/api/loan-accounts")
@RequiredArgsConstructor
public class LoanAccountDocumentController {

    private final LoanDocumentService loanDocumentService;

    @GetMapping("/{id}/repayments")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN')")
    public ResponseEntity<List<RepaymentResponse>> listRepayments(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return ResponseEntity.ok(loanDocumentService.listRepayments(id, principal));
    }

    @GetMapping("/{id}/repayments/{repaymentId}/receipt")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN')")
    public ResponseEntity<byte[]> downloadRepaymentReceipt(
            @PathVariable Long id,
            @PathVariable Long repaymentId,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        PdfFile file = loanDocumentService.generateRepaymentReceipt(id, repaymentId, principal);
        return PdfDocumentSupport.pdfResponse(file.content(), file.filename());
    }

    @GetMapping("/{id}/statement")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN')")
    public ResponseEntity<byte[]> downloadStatement(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        PdfFile file = loanDocumentService.generateStatementOfAccount(id, principal);
        return PdfDocumentSupport.pdfResponse(file.content(), file.filename());
    }
}
