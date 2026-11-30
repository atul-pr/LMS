package com.truedue.lms.origination.service;

import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.common.pdf.PdfDocumentSupport;
import com.truedue.lms.common.pdf.PdfDocumentSupport.KeyValueRow;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.customer.service.CustomerQueryService.CustomerSummary;
import com.truedue.lms.origination.dto.LoanApplicationResponse;
import com.truedue.lms.origination.statemachine.LoanStatus;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Generates formal Loan Sanction Letter PDFs for APPROVED or DISBURSED loan applications.
 */
@Service
@RequiredArgsConstructor
public class LoanSanctionLetterService {

    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal MONTHS_PER_YEAR = BigDecimal.valueOf(12);

    private final LoanApplicationService loanApplicationService;
    private final CustomerQueryService customerQueryService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public SanctionLetterFile generateSanctionLetter(Long applicationId, AuthPrincipal principal) {
        LoanApplicationResponse app = loanApplicationService.getById(applicationId, principal);
        if (!LoanStatus.APPROVED.name().equals(app.status())
                && !LoanStatus.DISBURSED.name().equals(app.status())) {
            throw new BadRequestException(
                    "SANCTION_LETTER_NOT_AVAILABLE",
                    "Sanction letter is only available for APPROVED or DISBURSED applications"
            );
        }

        CustomerSummary customer = customerQueryService.findById(app.customerId()).orElse(null);
        BigDecimal estimatedEmi = estimateMonthlyEmi(
                app.requestedAmount(),
                app.proposedInterestRate(),
                app.tenureMonths()
        );
        Instant now = Instant.now(clock);

        byte[] bytes = PdfDocumentSupport.buildDocument(
                "Loan Sanction Letter",
                "Application #" + app.applicationNumber(),
                now,
                doc -> {
                    PdfDocumentSupport.addParagraph(
                            doc,
                            "Dear " + (customer != null ? PdfDocumentSupport.safe(customer.fullName()) : "Customer")
                                    + ", we are pleased to confirm the sanction of your loan facility under the terms below."
                    );
                    PdfDocumentSupport.addKeyValueSection(doc, "Borrower Details", List.of(
                            new KeyValueRow("Customer ID", String.valueOf(app.customerId())),
                            new KeyValueRow("Full Name", customer != null ? customer.fullName() : "Customer #" + app.customerId()),
                            new KeyValueRow("Email", customer != null ? customer.email() : "-"),
                            new KeyValueRow("National ID (Masked)", customer != null ? customer.nationalIdMasked() : "-"),
                            new KeyValueRow("KYC Status", customer != null ? customer.kycStatus() : app.kycResult())
                    ));
                    PdfDocumentSupport.addKeyValueSection(doc, "Sanctioned Loan Terms", List.of(
                            new KeyValueRow("Application Number", app.applicationNumber()),
                            new KeyValueRow("Application Status", app.status()),
                            new KeyValueRow("Loan Product", app.productName() + " (" + app.productCode() + ")"),
                            new KeyValueRow("Sanctioned Principal", PdfDocumentSupport.money(app.requestedAmount())),
                            new KeyValueRow("Annual Interest Rate", app.proposedInterestRate().stripTrailingZeros().toPlainString() + "% p.a. (Reducing Balance)"),
                            new KeyValueRow("Tenure", app.tenureMonths() + " months"),
                            new KeyValueRow("Estimated Monthly EMI", PdfDocumentSupport.money(estimatedEmi)),
                            new KeyValueRow("Purpose", app.purpose()),
                            new KeyValueRow("Decision Timestamp", PdfDocumentSupport.formatTimestamp(app.decidedAt()))
                    ));
                    PdfDocumentSupport.addParagraph(
                            doc,
                            "Conditions: Disbursement is subject to completion of onboarding checks and adherence to repayment schedule."
                    );
                }
        );

        return new SanctionLetterFile(bytes, "sanction-letter-" + app.applicationNumber() + ".pdf");
    }

    private BigDecimal estimateMonthlyEmi(BigDecimal principal, BigDecimal annualRatePercent, int tenureMonths) {
        BigDecimal monthlyRate = annualRatePercent
                .divide(ONE_HUNDRED, MathContext.DECIMAL128)
                .divide(MONTHS_PER_YEAR, MathContext.DECIMAL128);
        if (monthlyRate.compareTo(BigDecimal.ZERO) == 0) {
            return principal.divide(BigDecimal.valueOf(tenureMonths), 2, RoundingMode.HALF_UP);
        }
        BigDecimal factor = BigDecimal.ONE.add(monthlyRate, MathContext.DECIMAL128).pow(tenureMonths, MathContext.DECIMAL128);
        BigDecimal numerator = principal.multiply(monthlyRate, MathContext.DECIMAL128).multiply(factor, MathContext.DECIMAL128);
        BigDecimal denominator = factor.subtract(BigDecimal.ONE, MathContext.DECIMAL128);
        return numerator.divide(denominator, 2, RoundingMode.HALF_UP);
    }

    public record SanctionLetterFile(byte[] content, String filename) {
    }
}
