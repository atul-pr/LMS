package com.truedue.lms.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.truedue.lms.auth.config.CorsProperties;
import com.truedue.lms.auth.config.JwtProperties;
import com.truedue.lms.auth.entity.Role;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.entity.User;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.auth.security.JsonAccessDeniedHandler;
import com.truedue.lms.auth.security.JsonAuthenticationEntryPoint;
import com.truedue.lms.auth.security.JwtAuthenticationFilter;
import com.truedue.lms.auth.security.SecurityConfig;
import com.truedue.lms.auth.service.JwtService;
import com.truedue.lms.common.config.TimeConfig;
import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.common.exception.GlobalExceptionHandler;
import com.truedue.lms.ledger.controller.LedgerController;
import com.truedue.lms.ledger.dto.TrialBalanceResponse;
import com.truedue.lms.ledger.dto.TrialBalanceResponse.AccountBalanceRow;
import com.truedue.lms.ledger.entity.LedgerAccountType;
import com.truedue.lms.ledger.service.LedgerQueryService;
import com.truedue.lms.loanaccount.controller.LoanAccountDocumentController;
import com.truedue.lms.loanaccount.service.LoanDocumentService;
import com.truedue.lms.loanaccount.service.LoanDocumentService.PdfFile;
import com.truedue.lms.origination.controller.LoanApplicationDocumentController;
import com.truedue.lms.origination.service.LoanSanctionLetterService;
import com.truedue.lms.origination.service.LoanSanctionLetterService.SanctionLetterFile;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@WebMvcTest(controllers = {
        LoanApplicationDocumentController.class,
        LoanAccountDocumentController.class,
        LedgerController.class
})
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        JsonAuthenticationEntryPoint.class,
        JsonAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        JwtService.class,
        TimeConfig.class
})
@EnableConfigurationProperties({JwtProperties.class, CorsProperties.class})
@TestPropertySource(properties = {
        "truedue.security.jwt.secret=test-only-signing-secret-must-exceed-32-bytes",
        "truedue.security.jwt.issuer=truedue-lms",
        "truedue.security.jwt.access-token-expiration=PT15M",
        "truedue.security.jwt.refresh-token-expiration=P7D",
        "truedue.cors.allowed-origins=http://localhost:4200"
})
class Phase8CDocumentsAndLedgerMockMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private LoanSanctionLetterService sanctionLetterService;

    @MockitoBean
    private LoanDocumentService loanDocumentService;

    @MockitoBean
    private LedgerQueryService ledgerQueryService;

    @Test
    void streamsPdfDocumentsWithAttachmentHeaders() throws Exception {
        String customerToken = issueToken(101L, "customer@truedue.test", RoleName.CUSTOMER);
        byte[] dummyPdf = "%PDF-1.4 dummy".getBytes(StandardCharsets.US_ASCII);

        when(sanctionLetterService.generateSanctionLetter(eq(55L), any(AuthPrincipal.class)))
                .thenReturn(new SanctionLetterFile(dummyPdf, "sanction-letter-APP-0055.pdf"));
        when(loanDocumentService.generateStatementOfAccount(eq(77L), any(AuthPrincipal.class)))
                .thenReturn(new PdfFile(dummyPdf, "statement-LN-0077.pdf"));
        when(loanDocumentService.generateRepaymentReceipt(eq(77L), eq(901L), any(AuthPrincipal.class)))
                .thenReturn(new PdfFile(dummyPdf, "repayment-receipt-PAY-901.pdf"));

        MvcResult sanctionResult = mockMvc.perform(get("/api/loan-applications/55/sanction-letter")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"sanction-letter-APP-0055.pdf\""))
                .andReturn();
        assertThat(new String(sanctionResult.getResponse().getContentAsByteArray(), StandardCharsets.US_ASCII))
                .startsWith("%PDF-");

        mockMvc.perform(get("/api/loan-accounts/77/statement")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"statement-LN-0077.pdf\""));

        mockMvc.perform(get("/api/loan-accounts/77/repayments/901/receipt")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"repayment-receipt-PAY-901.pdf\""));
    }

    @Test
    void sanctionLetterRejectsNonApprovedApplications() throws Exception {
        String customerToken = issueToken(101L, "customer@truedue.test", RoleName.CUSTOMER);
        when(sanctionLetterService.generateSanctionLetter(eq(56L), any(AuthPrincipal.class)))
                .thenThrow(new BadRequestException("SANCTION_LETTER_NOT_AVAILABLE", "Not approved"));

        mockMvc.perform(get("/api/loan-applications/56/sanction-letter")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SANCTION_LETTER_NOT_AVAILABLE"));
    }

    @Test
    void ledgerEndpointsRestrictToAdminOrApprover() throws Exception {
        String customerToken = issueToken(101L, "customer@truedue.test", RoleName.CUSTOMER);
        String approverToken = issueToken(202L, "approver@truedue.test", RoleName.APPROVER);

        mockMvc.perform(get("/api/ledger/trial-balance")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        TrialBalanceResponse tb = new TrialBalanceResponse(
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 1),
                new BigDecimal("100000.00"),
                new BigDecimal("100000.00"),
                true,
                new BigDecimal("0.00"),
                List.of(new AccountBalanceRow(
                        1L, "CASH", "Cash Control", LedgerAccountType.ASSET, null,
                        new BigDecimal("10000.00"), new BigDecimal("100000.00"), new BigDecimal("-90000.00"), "DEBIT"
                ))
        );
        when(ledgerQueryService.getTrialBalance(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1)))
                .thenReturn(tb);
        when(ledgerQueryService.listEntries(any(), any(), any(), any(), any(), any()))
                .thenReturn(new PagedResponse<>(List.of(), 0, 25, 0, 0, true, true));

        mockMvc.perform(get("/api/ledger/trial-balance")
                        .param("from", "2026-12-01")
                        .param("to", "2026-12-01")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + approverToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanced").value(true))
                .andExpect(jsonPath("$.totalDebits").value(100000.00))
                .andExpect(jsonPath("$.accounts[0].code").value("CASH"));

        mockMvc.perform(get("/api/ledger/entries")
                        .param("from", "2026-12-01")
                        .param("to", "2026-12-01")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + approverToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    private String issueToken(Long userId, String email, RoleName roleName) {
        Instant now = Instant.now();
        Role role = new Role(roleName, roleName.name(), now);
        User user = new User(email, "hash", "Test User", Set.of(role), now);
        ReflectionTestUtils.setField(user, "id", userId);
        return jwtService.generateAccessToken(user).token();
    }
}
