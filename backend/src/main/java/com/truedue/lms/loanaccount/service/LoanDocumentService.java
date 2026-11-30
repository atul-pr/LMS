package com.truedue.lms.loanaccount.service;

import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.exception.NotFoundException;
import com.truedue.lms.common.pdf.PdfDocumentSupport;
import com.truedue.lms.common.pdf.PdfDocumentSupport.KeyValueRow;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.customer.service.CustomerQueryService.CustomerSummary;
import com.truedue.lms.loanaccount.dto.EmiScheduleItemResponse;
import com.truedue.lms.loanaccount.dto.LoanAccountResponse;
import com.truedue.lms.loanaccount.dto.RepaymentResponse;
import com.truedue.lms.loanaccount.entity.Repayment;
import com.truedue.lms.loanaccount.repository.RepaymentRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Provides repayment history listings and PDF statements/receipts for authorized loan accounts.
 */
@Service
@RequiredArgsConstructor
public class LoanDocumentService {

    private final LoanAccountService loanAccountService;
    private final RepaymentRepository repaymentRepository;
    private final CustomerQueryService customerQueryService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<RepaymentResponse> listRepayments(Long accountId, AuthPrincipal principal) {
        LoanAccountResponse account = loanAccountService.getAccount(accountId, principal);
        return repaymentRepository.findByLoanAccountIdOrderByIdAsc(account.id()).stream()
                .map(repayment -> RepaymentResponse.from(
                        repayment,
                        account.outstandingPrincipal(),
                        account.outstandingInterest(),
                        account.accruedPenalty(),
                        null
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public PdfFile generateRepaymentReceipt(Long accountId, Long repaymentId, AuthPrincipal principal) {
        LoanAccountResponse account = loanAccountService.getAccount(accountId, principal);
        Repayment repayment = repaymentRepository.findById(repaymentId)
                .filter(candidate -> candidate.getLoanAccountId().equals(account.id()))
                .orElseThrow(() -> new NotFoundException(
                        "Repayment " + repaymentId + " not found for loan account " + accountId));

        CustomerSummary customer = customerQueryService.findById(account.customerId()).orElse(null);
        Instant now = Instant.now(clock);

        byte[] bytes = PdfDocumentSupport.buildDocument(
                "Repayment Receipt",
                "Reference #" + repayment.getPaymentReference() + "  |  Account " + account.accountNumber(),
                now,
                doc -> {
                    PdfDocumentSupport.addKeyValueSection(doc, "Receipt Summary", List.of(
                            new KeyValueRow("Payment Reference", repayment.getPaymentReference()),
                            new KeyValueRow("Payment Status", repayment.getStatus().name()),
                            new KeyValueRow("Payment Mode", repayment.getRepaymentMode().name()),
                            new KeyValueRow("Payment Method", repayment.getPaymentMethod().name()),
                            new KeyValueRow("Paid At", PdfDocumentSupport.formatTimestamp(repayment.getPaidAt())),
                            new KeyValueRow("Total Paid", PdfDocumentSupport.money(repayment.getAmount())),
                            new KeyValueRow("Principal Component", PdfDocumentSupport.money(repayment.getPrincipalComponent())),
                            new KeyValueRow("Interest Component", PdfDocumentSupport.money(repayment.getInterestComponent())),
                            new KeyValueRow("Penalty Component", PdfDocumentSupport.money(repayment.getPenaltyComponent()))
                    ));
                    PdfDocumentSupport.addKeyValueSection(doc, "Loan & Borrower Context", List.of(
                            new KeyValueRow("Loan Account", account.accountNumber()),
                            new KeyValueRow("Borrower", customer != null ? customer.fullName() : "Customer #" + account.customerId()),
                            new KeyValueRow("Current Account Status", account.status()),
                            new KeyValueRow("Current Outstanding Principal", PdfDocumentSupport.money(account.outstandingPrincipal())),
                            new KeyValueRow("Current Outstanding Interest", PdfDocumentSupport.money(account.outstandingInterest())),
                            new KeyValueRow("Current Accrued Penalty", PdfDocumentSupport.money(account.accruedPenalty()))
                    ));
                }
        );

        return new PdfFile(bytes, "repayment-receipt-" + repayment.getPaymentReference() + ".pdf");
    }

    @Transactional(readOnly = true)
    public PdfFile generateStatementOfAccount(Long accountId, AuthPrincipal principal) {
        LoanAccountResponse account = loanAccountService.getAccount(accountId, principal);
        List<EmiScheduleItemResponse> schedule = loanAccountService.getSchedule(accountId, principal);
        List<Repayment> repayments = repaymentRepository.findByLoanAccountIdOrderByIdAsc(account.id());
        CustomerSummary customer = customerQueryService.findById(account.customerId()).orElse(null);
        Instant now = Instant.now(clock);

        BigDecimal totalRemaining = safeMoney(account.outstandingPrincipal())
                .add(safeMoney(account.outstandingInterest()))
                .add(safeMoney(account.accruedPenalty()));

        List<List<String>> repaymentRows = repayments.stream()
                .map(rep -> List.of(
                        PdfDocumentSupport.formatTimestamp(rep.getPaidAt()),
                        rep.getPaymentReference(),
                        rep.getRepaymentMode().name(),
                        PdfDocumentSupport.money(rep.getPrincipalComponent()),
                        PdfDocumentSupport.money(rep.getInterestComponent()),
                        PdfDocumentSupport.money(rep.getPenaltyComponent()),
                        PdfDocumentSupport.money(rep.getAmount())
                ))
                .toList();

        List<List<String>> scheduleRows = schedule.stream()
                .map(item -> List.of(
                        String.valueOf(item.installmentNumber()),
                        String.valueOf(item.dueDate()),
                        PdfDocumentSupport.money(item.principalDue()),
                        PdfDocumentSupport.money(item.interestDue()),
                        PdfDocumentSupport.money(item.totalDue()),
                        PdfDocumentSupport.money(item.principalPaid()),
                        PdfDocumentSupport.money(item.interestPaid()),
                        item.status()
                ))
                .toList();

        byte[] bytes = PdfDocumentSupport.buildDocument(
                "Statement of Account",
                "Account #" + account.accountNumber(),
                now,
                doc -> {
                    PdfDocumentSupport.addKeyValueSection(doc, "Account Summary", List.of(
                            new KeyValueRow("Account Number", account.accountNumber()),
                            new KeyValueRow("Borrower", customer != null ? customer.fullName() + " (" + customer.email() + ")" : "Customer #" + account.customerId()),
                            new KeyValueRow("Account Status", account.status() + " (" + account.classification() + ", DPD " + account.dpd() + ")"),
                            new KeyValueRow("Principal Disbursed", PdfDocumentSupport.money(account.principalAmount())),
                            new KeyValueRow("Interest Rate", account.interestRate().stripTrailingZeros().toPlainString() + "% p.a."),
                            new KeyValueRow("Tenure", account.tenureMonths() + " months"),
                            new KeyValueRow("Disbursed At", PdfDocumentSupport.formatTimestamp(account.disbursedAt())),
                            new KeyValueRow("Outstanding Principal", PdfDocumentSupport.money(account.outstandingPrincipal())),
                            new KeyValueRow("Outstanding Interest", PdfDocumentSupport.money(account.outstandingInterest())),
                            new KeyValueRow("Accrued Penalty", PdfDocumentSupport.money(account.accruedPenalty())),
                            new KeyValueRow("Total Remaining Balance", PdfDocumentSupport.money(totalRemaining)),
                            new KeyValueRow("Next Due Date", account.nextDueDate() != null ? account.nextDueDate().toString() : "Settled")
                    ));
                    PdfDocumentSupport.addDataTable(
                            doc,
                            "Repayment Transactions",
                            List.of("Paid At", "Reference", "Mode", "Principal", "Interest", "Penalty", "Total"),
                            repaymentRows,
                            new float[]{19f, 20f, 19f, 10f, 10f, 10f, 12f}
                    );
                    PdfDocumentSupport.addDataTable(
                            doc,
                            "Amortization Schedule",
                            List.of("#", "Due Date", "Principal Due", "Interest Due", "Total EMI", "Principal Paid", "Interest Paid", "Status"),
                            scheduleRows,
                            new float[]{6f, 14f, 13f, 13f, 13f, 14f, 14f, 13f}
                    );
                }
        );

        return new PdfFile(bytes, "statement-" + account.accountNumber() + ".pdf");
    }

    private BigDecimal safeMoney(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    public record PdfFile(byte[] content, String filename) {
    }
}
