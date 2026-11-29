package com.truedue.lms.monitoring.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.truedue.lms.auth.config.CorsProperties;
import com.truedue.lms.auth.config.JwtProperties;
import com.truedue.lms.auth.entity.Role;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.entity.User;
import com.truedue.lms.auth.security.JsonAccessDeniedHandler;
import com.truedue.lms.auth.security.JsonAuthenticationEntryPoint;
import com.truedue.lms.auth.security.JwtAuthenticationFilter;
import com.truedue.lms.auth.security.SecurityConfig;
import com.truedue.lms.auth.service.JwtService;
import com.truedue.lms.common.config.TimeConfig;
import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.common.exception.GlobalExceptionHandler;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.monitoring.domain.OverdueClassification;
import com.truedue.lms.monitoring.dto.BucketMetricResponse;
import com.truedue.lms.monitoring.dto.MonitoringSummaryResponse;
import com.truedue.lms.monitoring.dto.RiskyAccountResponse;
import com.truedue.lms.monitoring.service.MonitoringQueryService;
import java.math.BigDecimal;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = MonitoringController.class)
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
class MonitoringControllerMockMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private MonitoringQueryService monitoringQueryService;

    @Test
    void customerReceives403OnAllMonitoringEndpoints() throws Exception {
        String customerToken = issueToken(101L, "customer@truedue.test", RoleName.CUSTOMER);

        mockMvc.perform(get("/api/monitoring/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(get("/api/monitoring/buckets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(get("/api/monitoring/risky-accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void staffRolesReceiveSummaryBucketsAndRiskyAccounts() throws Exception {
        String officerToken = issueToken(201L, "officer@truedue.test", RoleName.LOAN_OFFICER);
        String approverToken = issueToken(301L, "approver@truedue.test", RoleName.APPROVER);
        String adminToken = issueToken(1L, "admin@truedue.test", RoleName.ADMIN);

        when(monitoringQueryService.getSummary()).thenReturn(new MonitoringSummaryResponse(
                4L,
                new BigDecimal("5000.00"),
                new BigDecimal("2700.00"),
                1L,
                new BigDecimal("25.00")
        ));
        when(monitoringQueryService.getBuckets()).thenReturn(List.of(
                new BucketMetricResponse(OverdueClassification.NPA, 1L, new BigDecimal("1700.00"))
        ));
        when(monitoringQueryService.getRiskyAccounts(0, 10, 1)).thenReturn(new PagedResponse<>(
                List.of(new RiskyAccountResponse(
                        1L, 4L, "LN-M-4", 104L, 110,
                        OverdueClassification.NPA, LoanAccountStatus.DELINQUENT,
                        new BigDecimal("1700.00"), new BigDecimal("1700.00"),
                        LocalDate.of(2026, 8, 11)
                )),
                0, 10, 1L, 1, true, true
        ));

        mockMvc.perform(get("/api/monitoring/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAccounts").value(4))
                .andExpect(jsonPath("$.overdueAmount").value(2700.00))
                .andExpect(jsonPath("$.npaPercentage").value(25.00));

        mockMvc.perform(get("/api/monitoring/buckets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + approverToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].classification").value("NPA"))
                .andExpect(jsonPath("$[0].accountCount").value(1));

        mockMvc.perform(get("/api/monitoring/risky-accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].accountNumber").value("LN-M-4"))
                .andExpect(jsonPath("$.content[0].riskRank").value(1));
    }

    private String issueToken(Long userId, String email, RoleName roleName) {
        Instant now = Instant.now();
        Role role = new Role(roleName, roleName.name(), now);
        User user = new User(email, "hashed", "Demo User", Set.of(role), now);
        ReflectionTestUtils.setField(user, "id", userId);
        return jwtService.generateAccessToken(user).token();
    }
}
