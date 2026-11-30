package com.truedue.lms.origination.controller;

import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.pdf.PdfDocumentSupport;
import com.truedue.lms.origination.service.LoanSanctionLetterService;
import com.truedue.lms.origination.service.LoanSanctionLetterService.SanctionLetterFile;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Streams sanction letter PDFs for approved or disbursed loan applications.
 */
@RestController
@RequestMapping("/api/loan-applications")
@RequiredArgsConstructor
public class LoanApplicationDocumentController {

    private final LoanSanctionLetterService sanctionLetterService;

    @GetMapping("/{id}/sanction-letter")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN')")
    public ResponseEntity<byte[]> downloadSanctionLetter(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        SanctionLetterFile file = sanctionLetterService.generateSanctionLetter(id, principal);
        return PdfDocumentSupport.pdfResponse(file.content(), file.filename());
    }
}
