package com.truedue.lms.loanaccount.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.truedue.lms.common.exception.GlobalExceptionHandler;
import com.truedue.lms.loanaccount.dto.ForeclosureQuoteResponse;
import com.truedue.lms.loanaccount.dto.LoanAccountResponse;
import com.truedue.lms.loanaccount.service.LoanAccountService;
import com.truedue.lms.loanaccount.service.LoanAccountWriteOffService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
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

@WebMvcTest(controllers = {LoanAccountController.class, LoanAccountWriteOffController.class})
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
class LoanAccountServicingMockMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private LoanAccountService loanAccountService;

    @MockitoBean
    private LoanAccountWriteOffService writeOffService;

    @Test
    void customerGetsForeclosureQuoteAndOnlyAdminCanWriteOff() throws Exception {
        String customerToken = issueToken(101L, "customer@truedue.test", RoleName.CUSTOMER);
        String adminToken = issueToken(1L, "admin@truedue.test", RoleName.ADMIN);

        when(loanAccountService.getForeclosureQuote(eq(77L), any(AuthPrincipal.class)))
                .thenReturn(new ForeclosureQuoteResponse(
                        77L,
                        "LN-TEST0077",
                        LocalDate.of(2026, 12, 1),
                        new BigDecimal("10000.00"),
                        new BigDecimal("50.00"),
                        new BigDecimal("12.00"),
                        new BigDecimal("10062.00")
                ));

        mockMvc.perform(get("/api/loan-accounts/77/foreclosure-quote")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPayoffAmount").value(10062.00));

        mockMvc.perform(post("/api/loan-accounts/77/write-off")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"NPA default\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/loan-accounts/77/write-off")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        Instant now = Instant.parse("2026-12-01T00:00:00Z");
        when(writeOffService.writeOff(77L, "NPA default")).thenReturn(new LoanAccountResponse(
                77L, "LN-TEST0077", 55L, 11L, 1L,
                new BigDecimal("10000.00"), new BigDecimal("12.0000"), 12,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                95, "NPA", "WRITTEN_OFF", now, null, now,
                "NPA default", now, 2L, now, now
        ));

        mockMvc.perform(post("/api/loan-accounts/77/write-off")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"NPA default\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WRITTEN_OFF"))
                .andExpect(jsonPath("$.writeOffReason").value("NPA default"));
    }

    private String issueToken(Long userId, String email, RoleName roleName) {
        Instant now = Instant.now();
        Role role = new Role(roleName, roleName.name(), now);
        User user = new User(email, "hashed", "Demo User", Set.of(role), now);
        ReflectionTestUtils.setField(user, "id", userId);
        return jwtService.generateAccessToken(user).token();
    }
}
