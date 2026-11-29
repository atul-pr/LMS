package com.rinkosh.lms.customer.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rinkosh.lms.auth.config.CorsProperties;
import com.rinkosh.lms.auth.config.JwtProperties;
import com.rinkosh.lms.auth.entity.Role;
import com.rinkosh.lms.auth.entity.RoleName;
import com.rinkosh.lms.auth.entity.User;
import com.rinkosh.lms.auth.security.AuthPrincipal;
import com.rinkosh.lms.auth.security.JsonAccessDeniedHandler;
import com.rinkosh.lms.auth.security.JsonAuthenticationEntryPoint;
import com.rinkosh.lms.auth.security.JwtAuthenticationFilter;
import com.rinkosh.lms.auth.security.SecurityConfig;
import com.rinkosh.lms.auth.service.JwtService;
import com.rinkosh.lms.common.config.TimeConfig;
import com.rinkosh.lms.common.exception.GlobalExceptionHandler;
import com.rinkosh.lms.customer.dto.CustomerProfileResponse;
import com.rinkosh.lms.customer.service.CustomerService;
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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = CustomerController.class)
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
        "rinkosh.security.jwt.secret=test-only-signing-secret-must-exceed-32-bytes",
        "rinkosh.security.jwt.issuer=rinkosh-lms",
        "rinkosh.security.jwt.access-token-expiration=PT15M",
        "rinkosh.security.jwt.refresh-token-expiration=P7D",
        "rinkosh.cors.allowed-origins=http://localhost:4200"
})
class CustomerControllerMockMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private CustomerService customerService;

    @Test
    void customerCanCreateOwnProfile() throws Exception {
        String token = issueToken(101L, "aarav.mehta@rinkosh.test", RoleName.CUSTOMER);
        when(customerService.createOwnProfile(any(AuthPrincipal.class), any()))
                .thenReturn(sampleResponse(11L, 101L));

        mockMvc.perform(post("/api/customers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Aarav Mehta",
                                  "email": "aarav.mehta@rinkosh.test",
                                  "phone": "+91-9876543210",
                                  "nationalIdMasked": "XXXX-XXXX-4321",
                                  "dateOfBirth": "1994-05-14",
                                  "monthlyIncome": 75000.00
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(11))
                .andExpect(jsonPath("$.kycStatus").value("PENDING"));
    }

    @Test
    void invalidCreatePayloadReturnsBeanValidationErrors() throws Exception {
        String token = issueToken(101L, "aarav.mehta@rinkosh.test", RoleName.CUSTOMER);

        mockMvc.perform(post("/api/customers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "",
                                  "email": "bad-email",
                                  "phone": "abc",
                                  "nationalIdMasked": "12",
                                  "dateOfBirth": "2099-01-01",
                                  "monthlyIncome": -10.00
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.fullName").exists())
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.fieldErrors.phone").exists())
                .andExpect(jsonPath("$.fieldErrors.nationalIdMasked").exists())
                .andExpect(jsonPath("$.fieldErrors.dateOfBirth").exists())
                .andExpect(jsonPath("$.fieldErrors.monthlyIncome").exists());
    }

    @Test
    void loanOfficerCannotCreateCustomerProfile() throws Exception {
        String officerToken = issueToken(201L, "officer@rinkosh.test", RoleName.LOAN_OFFICER);

        mockMvc.perform(post("/api/customers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + officerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Aarav Mehta",
                                  "email": "aarav.mehta@rinkosh.test",
                                  "phone": "+91-9876543210",
                                  "nationalIdMasked": "XXXX-XXXX-4321",
                                  "dateOfBirth": "1994-05-14",
                                  "monthlyIncome": 75000.00
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void customerCanFetchOwnProfileViaMe() throws Exception {
        String token = issueToken(101L, "aarav.mehta@rinkosh.test", RoleName.CUSTOMER);
        when(customerService.getOwnProfile(any(AuthPrincipal.class)))
                .thenReturn(sampleResponse(11L, 101L));

        mockMvc.perform(get("/api/customers/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(101));
    }

    @Test
    void serviceOwnershipDenialMapsTo403() throws Exception {
        String token = issueToken(102L, "other@rinkosh.test", RoleName.CUSTOMER);
        when(customerService.getProfileById(eq(11L), any(AuthPrincipal.class)))
                .thenThrow(new AccessDeniedException("Customers can only view their own profile"));

        mockMvc.perform(get("/api/customers/11")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void loanOfficerCanViewCustomerProfileById() throws Exception {
        String officerToken = issueToken(201L, "officer@rinkosh.test", RoleName.LOAN_OFFICER);
        when(customerService.getProfileById(eq(11L), any(AuthPrincipal.class)))
                .thenReturn(sampleResponse(11L, 101L));

        mockMvc.perform(get("/api/customers/11")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(11));
    }

    @Test
    void unauthenticatedGetReturns401() throws Exception {
        mockMvc.perform(get("/api/customers/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    private CustomerProfileResponse sampleResponse(Long id, Long userId) {
        Instant now = Instant.parse("2026-11-29T12:00:00Z");
        return new CustomerProfileResponse(
                id,
                userId,
                "Aarav Mehta",
                "aarav.mehta@rinkosh.test",
                "+91-9876543210",
                "XXXX-XXXX-4321",
                LocalDate.of(1994, 5, 14),
                new BigDecimal("75000.00"),
                null,
                "PENDING",
                now,
                now
        );
    }

    private String issueToken(Long userId, String email, RoleName roleName) {
        Instant now = Instant.now();
        Role role = new Role(roleName, roleName.name(), now);
        User user = new User(email, "hashed", "Demo User", Set.of(role), now);
        ReflectionTestUtils.setField(user, "id", userId);
        return jwtService.generateAccessToken(user).token();
    }
}
