package com.truedue.lms.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.truedue.lms.audit.entity.AuditLog;
import com.truedue.lms.audit.repository.AuditLogRepository;
import com.truedue.lms.auth.entity.Role;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.entity.User;
import com.truedue.lms.auth.repository.RoleRepository;
import com.truedue.lms.auth.repository.UserRepository;
import com.truedue.lms.ledger.entity.LedgerEntry;
import com.truedue.lms.ledger.entity.LedgerEntryType;
import com.truedue.lms.ledger.repository.LedgerEntryRepository;
import com.truedue.lms.loanaccount.entity.EmiInstallment;
import com.truedue.lms.loanaccount.entity.EmiInstallmentStatus;
import com.truedue.lms.loanaccount.repository.EmiInstallmentRepository;
import com.truedue.lms.origination.entity.LoanProduct;
import com.truedue.lms.origination.entity.LoanProductStatus;
import com.truedue.lms.origination.repository.LoanProductRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = {
        "truedue.security.jwt.secret=integration-test-jwt-signing-secret-must-exceed-32-bytes",
        "truedue.security.jwt.issuer=truedue-lms",
        "truedue.cors.allowed-origins=http://localhost:4200",
        "truedue.rate-limit.login-capacity=100",
        "truedue.rate-limit.repayment-capacity=100"
})
@AutoConfigureMockMvc
@AutoConfigureObservability
abstract class AbstractFullLendingFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private LoanProductRepository loanProductRepository;

    @Autowired
    private EmiInstallmentRepository emiInstallmentRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void fullLendingLifecycleProducesBalancedLedgerAndAuditRows() throws Exception {
        String rawPassword = "IntegrationPass!2026";
        User customerUser = createUser("it.customer@truedue.test", "Aarav Customer", rawPassword, RoleName.CUSTOMER);
        User officerUser = createUser("it.officer@truedue.test", "Priya Officer", rawPassword, RoleName.LOAN_OFFICER);
        User approverUser = createUser("it.approver@truedue.test", "Rohan Approver", rawPassword, RoleName.APPROVER);
        LoanProduct product = createProduct();

        String customerToken = loginAndExtractToken(customerUser.getEmail(), rawPassword);
        String officerToken = loginAndExtractToken(officerUser.getEmail(), rawPassword);
        String approverToken = loginAndExtractToken(approverUser.getEmail(), rawPassword);

        // 1. Customer creates profile, draft loan application, and submits it.
        mockMvc.perform(post("/api/customers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Aarav Customer",
                                  "email": "it.customer@truedue.test",
                                  "phone": "+91-9876543210",
                                  "nationalIdMasked": "XXXX-XXXX-4321",
                                  "dateOfBirth": "1994-06-15",
                                  "monthlyIncome": 120000.00
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kycStatus").value("PENDING"));

        MvcResult draftResult = mockMvc.perform(post("/api/loan-applications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "productId": %d,
                                  "requestedAmount": 100000.00,
                                  "tenureMonths": 12,
                                  "purpose": "Equipment purchase"
                                }
                                """.formatted(product.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn();
        long applicationId = objectMapper.readTree(draftResult.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/loan-applications/{id}/submit", applicationId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        // 2. Officer runs review (KYC + credit score).
        mockMvc.perform(post("/api/loan-applications/{id}/start-review", applicationId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"))
                .andExpect(jsonPath("$.kycResult").value("VERIFIED"))
                .andExpect(jsonPath("$.creditScore").isNumber());

        // 3. Approver approves (maker-checker enforced) and disburses.
        mockMvc.perform(post("/api/loan-applications/{id}/approve", applicationId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + approverToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        MvcResult disburseResult = mockMvc.perform(post("/api/applications/{id}/disburse", applicationId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + approverToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.principalAmount").value(100000.00))
                .andReturn();

        JsonNode accountJson = objectMapper.readTree(disburseResult.getResponse().getContentAsString());
        long loanAccountId = accountJson.get("id").asLong();
        String accountNumber = accountJson.get("accountNumber").asText();

        List<EmiInstallment> schedule = emiInstallmentRepository
                .findByLoanAccountIdOrderByInstallmentNumberAsc(loanAccountId);
        assertThat(schedule).hasSize(12);
        BigDecimal totalSchedulePrincipal = schedule.stream()
                .map(EmiInstallment::getPrincipalDue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(totalSchedulePrincipal).isEqualByComparingTo("100000.00");

        // 4. Customer posts a repayment covering full installment #1 (8884.88) + partial installment #2.
        MvcResult repaymentResult = mockMvc.perform(post("/api/loan-accounts/{id}/repayments", loanAccountId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .header("Idempotency-Key", "it-repay-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 15000.00,
                                  "paymentMethod": "UPI"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value(15000.00))
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"))
                .andReturn();

        JsonNode repaymentJson = objectMapper.readTree(repaymentResult.getResponse().getContentAsString());
        String paymentRef = repaymentJson.get("paymentReference").asText();
        BigDecimal principalComponent = repaymentJson.get("principalComponent").decimalValue();
        BigDecimal interestComponent = repaymentJson.get("interestComponent").decimalValue();
        assertThat(principalComponent.add(interestComponent)).isEqualByComparingTo("15000.00");

        List<EmiInstallment> updatedSchedule = emiInstallmentRepository
                .findByLoanAccountIdOrderByInstallmentNumberAsc(loanAccountId);
        assertThat(updatedSchedule.get(0).getStatus()).isEqualTo(EmiInstallmentStatus.PAID);
        assertThat(updatedSchedule.get(1).getStatus()).isEqualTo(EmiInstallmentStatus.PARTIAL);

        // 5. Confirm double-entry ledger balance for disbursement, repayment, and overall ledger.
        List<LedgerEntry> disbursementEntries = ledgerEntryRepository.findByTransactionRefOrderByIdAsc(accountNumber);
        assertThat(disbursementEntries).hasSize(2);
        assertBalanced(disbursementEntries, new BigDecimal("100000.00"));

        List<LedgerEntry> repaymentEntries = ledgerEntryRepository.findByTransactionRefOrderByIdAsc(paymentRef);
        assertThat(repaymentEntries).hasSize(3);
        assertBalanced(repaymentEntries, new BigDecimal("15000.00"));

        BigDecimal globalDebits = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM ledger_entries WHERE entry_type = 'DEBIT'",
                BigDecimal.class
        );
        BigDecimal globalCredits = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM ledger_entries WHERE entry_type = 'CREDIT'",
                BigDecimal.class
        );
        assertThat(globalDebits).isEqualByComparingTo("115000.00");
        assertThat(globalCredits).isEqualByComparingTo("115000.00");

        // 6. Confirm audit log rows exist in chronological order for application and repayment.
        mockMvc.perform(get("/api/applications/{id}/history", applicationId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].action").value("SUBMIT"))
                .andExpect(jsonPath("$[0].actorUserId").value(customerUser.getId()))
                .andExpect(jsonPath("$[1].action").value("START_REVIEW"))
                .andExpect(jsonPath("$[1].actorUserId").value(officerUser.getId()))
                .andExpect(jsonPath("$[2].action").value("APPROVE"))
                .andExpect(jsonPath("$[2].actorUserId").value(approverUser.getId()))
                .andExpect(jsonPath("$[3].action").value("DISBURSE"))
                .andExpect(jsonPath("$[3].actorUserId").value(approverUser.getId()));

        List<AuditLog> accountAudits = auditLogRepository
                .findByEntityTypeAndEntityIdOrderByCreatedAtAscIdAsc("LOAN_ACCOUNT", loanAccountId);
        assertThat(accountAudits).hasSize(1);
        assertThat(accountAudits.get(0).getAction()).isEqualTo("REPAYMENT_POSTED");
        assertThat(accountAudits.get(0).getActorUserId()).isEqualTo(customerUser.getId());

        Integer outboxCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM outbox_events WHERE event_type IN ('LOAN_APPROVED', 'REPAYMENT_RECEIVED')",
                Integer.class
        );
        assertThat(outboxCount).isEqualTo(2);

        // 7. Part-prepayment (reduce tenure) + Foreclosure quote & payoff close the loan cleanly.
        mockMvc.perform(post("/api/loan-accounts/{id}/repayments", loanAccountId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .header("Idempotency-Key", "it-prepay-002")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 30000.00,
                                  "paymentMethod": "BANK_TRANSFER",
                                  "mode": "PART_PREPAYMENT_REDUCE_TENURE"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mode").value("PART_PREPAYMENT_REDUCE_TENURE"));

        MvcResult quoteResult = mockMvc.perform(get("/api/loan-accounts/{id}/foreclosure-quote", loanAccountId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andReturn();
        BigDecimal totalPayoff = objectMapper.readTree(quoteResult.getResponse().getContentAsString())
                .get("totalPayoffAmount")
                .decimalValue();

        mockMvc.perform(post("/api/loan-accounts/{id}/repayments", loanAccountId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .header("Idempotency-Key", "it-foreclose-003")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": %s,
                                  "paymentMethod": "UPI",
                                  "mode": "FORECLOSURE"
                                }
                                """.formatted(totalPayoff.toPlainString())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accountStatus").value("CLOSED"))
                .andExpect(jsonPath("$.outstandingPrincipal").value(0));

        BigDecimal postCloseDebits = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM ledger_entries WHERE entry_type = 'DEBIT'",
                BigDecimal.class
        );
        BigDecimal postCloseCredits = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM ledger_entries WHERE entry_type = 'CREDIT'",
                BigDecimal.class
        );
        assertThat(postCloseDebits).isEqualByComparingTo(postCloseCredits);

        // 8. Verify PostgreSQL monthly partitioning on ledger_entries, PDF generation, and Trial Balance parity.
        String ledgerRelKind = jdbcTemplate.queryForObject(
                "SELECT c.relkind::text FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace "
                        + "WHERE n.nspname = current_schema() AND c.relname = 'ledger_entries'",
                String.class
        );
        assertThat(ledgerRelKind).isEqualTo("p");

        Integer partitionCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pg_inherits i "
                        + "JOIN pg_class parent ON parent.oid = i.inhparent "
                        + "JOIN pg_namespace n ON n.oid = parent.relnamespace "
                        + "WHERE n.nspname = current_schema() AND parent.relname = 'ledger_entries'",
                Integer.class
        );
        assertThat(partitionCount).isGreaterThanOrEqualTo(30);

        MvcResult sanctionPdf = mockMvc.perform(get("/api/loan-applications/{id}/sanction-letter", applicationId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(sanctionPdf.getResponse().getContentType()).isEqualTo(MediaType.APPLICATION_PDF_VALUE);
        assertThat(new String(sanctionPdf.getResponse().getContentAsByteArray(), 0, 5)).isEqualTo("%PDF-");

        MvcResult repaymentsList = mockMvc.perform(get("/api/loan-accounts/{id}/repayments", loanAccountId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andReturn();
        Long firstRepaymentId = objectMapper.readTree(repaymentsList.getResponse().getContentAsString())
                .get(0).get("id").asLong();

        MvcResult receiptPdf = mockMvc.perform(get("/api/loan-accounts/{id}/repayments/{repId}/receipt",
                        loanAccountId, firstRepaymentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(new String(receiptPdf.getResponse().getContentAsByteArray(), 0, 5)).isEqualTo("%PDF-");

        MvcResult statementPdf = mockMvc.perform(get("/api/loan-accounts/{id}/statement", loanAccountId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(new String(statementPdf.getResponse().getContentAsByteArray(), 0, 5)).isEqualTo("%PDF-");

        mockMvc.perform(get("/api/ledger/trial-balance")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        MvcResult trialBalanceResult = mockMvc.perform(get("/api/ledger/trial-balance")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + approverToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanced").value(true))
                .andReturn();
        JsonNode tbJson = objectMapper.readTree(trialBalanceResult.getResponse().getContentAsString());
        assertThat(tbJson.get("totalDebits").decimalValue()).isEqualByComparingTo(postCloseDebits);
        assertThat(tbJson.get("totalCredits").decimalValue()).isEqualByComparingTo(postCloseCredits);

        String todayUtc = java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString();
        mockMvc.perform(get("/api/ledger/entries")
                        .param("from", todayUtc)
                        .param("to", todayUtc)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + approverToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(org.hamcrest.Matchers.greaterThan(0)));

        // 9. Verify ADMIN-only Prometheus scrape endpoint & custom Micrometer repayment timer.
        User adminUser = createUser("it.admin@truedue.test", "Admin User", rawPassword, RoleName.ADMIN);
        String adminToken = loginAndExtractToken(adminUser.getEmail(), rawPassword);

        mockMvc.perform(get("/actuator/prometheus")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        MvcResult prometheusResult = mockMvc.perform(get("/actuator/prometheus")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(prometheusResult.getResponse().getContentAsString())
                .contains("truedue_repayment_duration_seconds");
    }

    private void assertBalanced(List<LedgerEntry> entries, BigDecimal expectedTotal) {
        BigDecimal debits = entries.stream()
                .filter(e -> e.getEntryType() == LedgerEntryType.DEBIT)
                .map(LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credits = entries.stream()
                .filter(e -> e.getEntryType() == LedgerEntryType.CREDIT)
                .map(LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debits).isEqualByComparingTo(expectedTotal);
        assertThat(credits).isEqualByComparingTo(expectedTotal);
    }

    private User createUser(String email, String fullName, String rawPassword, RoleName roleName) {
        Role role = roleRepository.findByName(roleName)
                .orElseThrow(() -> new IllegalStateException("Missing seeded role: " + roleName));
        User user = new User(email, passwordEncoder.encode(rawPassword), fullName, Set.of(role), Instant.now());
        return userRepository.save(user);
    }

    private LoanProduct createProduct() {
        Instant now = Instant.now();
        return loanProductRepository.save(new LoanProduct(
                "PL-IT-01",
                "Integration Personal Loan",
                new BigDecimal("10000.00"),
                new BigDecimal("500000.00"),
                new BigDecimal("12.0000"),
                new BigDecimal("1.0000"),
                3,
                60,
                LoanProductStatus.ACTIVE,
                now
        ));
    }

    private String loginAndExtractToken(String email, String password) throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "%s"
                                }
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(loginResult.getResponse().getContentAsString())
                .get("accessToken")
                .asText();
    }
}
