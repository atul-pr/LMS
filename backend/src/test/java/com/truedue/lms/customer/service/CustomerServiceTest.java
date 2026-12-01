package com.truedue.lms.customer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.exception.ConflictException;
import com.truedue.lms.common.exception.NotFoundException;
import com.truedue.lms.customer.dto.CreateCustomerProfileRequest;
import com.truedue.lms.customer.dto.CustomerProfileResponse;
import com.truedue.lms.customer.entity.Customer;
import com.truedue.lms.customer.repository.CustomerRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-11-29T12:00:00Z");

    @Mock
    private CustomerRepository customerRepository;

    private CustomerService customerService;

    @BeforeEach
    void setUp() {
        customerService = new CustomerService(customerRepository, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
    }

    @Test
    void customerCreatesOwnProfileWithNormalizedEmailAndPendingKyc() {
        AuthPrincipal principal = new AuthPrincipal(101L, "aarav.mehta@truedue.test", Set.of("CUSTOMER"));
        CreateCustomerProfileRequest request = new CreateCustomerProfileRequest(
                "  Aarav Mehta ",
                " Aarav.Mehta@TrueDue.Test ",
                " +91-9876543210 ",
                "XXXX-XXXX-4321",
                LocalDate.of(1994, 5, 14),
                new BigDecimal("75000.5")
        );

        when(customerRepository.existsByUserId(101L)).thenReturn(false);
        when(customerRepository.existsByEmailIgnoreCase("aarav.mehta@truedue.test")).thenReturn(false);
        when(customerRepository.save(any(Customer.class))).thenAnswer(invocation -> {
            Customer saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 11L);
            return saved;
        });

        CustomerProfileResponse response = customerService.createOwnProfile(principal, request);

        assertThat(response.id()).isEqualTo(11L);
        assertThat(response.userId()).isEqualTo(101L);
        assertThat(response.fullName()).isEqualTo("Aarav Mehta");
        assertThat(response.email()).isEqualTo("aarav.mehta@truedue.test");
        assertThat(response.monthlyIncome()).isEqualByComparingTo("75000.50");
        assertThat(response.kycStatus()).isEqualTo("PENDING");
    }

    @Test
    void nonCustomerCannotCreateProfileViaService() {
        AuthPrincipal officer = new AuthPrincipal(201L, "officer@truedue.test", Set.of("LOAN_OFFICER"));
        CreateCustomerProfileRequest request = sampleRequest();

        assertThatThrownBy(() -> customerService.createOwnProfile(officer, request))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void duplicateUserIdRejectedWithConflict() {
        AuthPrincipal principal = new AuthPrincipal(101L, "aarav.mehta@truedue.test", Set.of("CUSTOMER"));
        when(customerRepository.existsByUserId(101L)).thenReturn(true);

        assertThatThrownBy(() -> customerService.createOwnProfile(principal, sampleRequest()))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void customerCanViewOwnProfileById() {
        Customer customer = buildCustomer(11L, 101L);
        AuthPrincipal owner = new AuthPrincipal(101L, "aarav.mehta@truedue.test", Set.of("CUSTOMER"));
        when(customerRepository.findById(11L)).thenReturn(Optional.of(customer));

        CustomerProfileResponse response = customerService.getProfileById(11L, owner);

        assertThat(response.id()).isEqualTo(11L);
        assertThat(response.userId()).isEqualTo(101L);
    }

    @Test
    void customerCannotViewAnotherCustomersProfileById() {
        Customer customer = buildCustomer(11L, 101L);
        AuthPrincipal otherCustomer = new AuthPrincipal(102L, "other@truedue.test", Set.of("CUSTOMER"));
        when(customerRepository.findById(11L)).thenReturn(Optional.of(customer));

        assertThatThrownBy(() -> customerService.getProfileById(11L, otherCustomer))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void adminAndLoanOfficerCanViewAnyCustomerProfile() {
        Customer customer = buildCustomer(11L, 101L);
        when(customerRepository.findById(11L)).thenReturn(Optional.of(customer));

        AuthPrincipal admin = new AuthPrincipal(1L, "admin@truedue.test", Set.of("ADMIN"));
        AuthPrincipal loanOfficer = new AuthPrincipal(2L, "officer@truedue.test", Set.of("LOAN_OFFICER"));

        assertThat(customerService.getProfileById(11L, admin).id()).isEqualTo(11L);
        assertThat(customerService.getProfileById(11L, loanOfficer).id()).isEqualTo(11L);
    }

    @Test
    void approverCanViewCustomerProfileViaService() {
        Customer customer = buildCustomer(11L, 101L);
        AuthPrincipal approver = new AuthPrincipal(3L, "approver@truedue.test", Set.of("APPROVER"));
        when(customerRepository.findById(11L)).thenReturn(Optional.of(customer));

        CustomerProfileResponse response = customerService.getProfileById(11L, approver);
        assertThat(response.id()).isEqualTo(11L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listCustomersAppliesFiltersAndMapsResults() {
        Customer customer = buildCustomer(11L, 101L);
        when(customerRepository.findAll(
                any(org.springframework.data.jpa.domain.Specification.class),
                any(org.springframework.data.domain.Pageable.class)
        )).thenReturn(new org.springframework.data.domain.PageImpl<>(java.util.List.of(customer)));

        var page = customerService.listCustomers(
                "aarav",
                com.truedue.lms.customer.entity.KycStatus.PENDING,
                org.springframework.data.domain.PageRequest.of(0, 20)
        );

        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.content()).hasSize(1);
        assertThat(page.content().get(0).email()).isEqualTo("aarav.mehta@truedue.test");
    }

    @Test
    void missingCustomerThrowsNotFound() {
        AuthPrincipal admin = new AuthPrincipal(1L, "admin@truedue.test", Set.of("ADMIN"));
        when(customerRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> customerService.getProfileById(999L, admin))
                .isInstanceOf(NotFoundException.class);
    }

    private CreateCustomerProfileRequest sampleRequest() {
        return new CreateCustomerProfileRequest(
                "Aarav Mehta",
                "aarav.mehta@truedue.test",
                "+91-9876543210",
                "XXXX-XXXX-4321",
                LocalDate.of(1994, 5, 14),
                new BigDecimal("75000.00")
        );
    }

    private Customer buildCustomer(Long customerId, Long userId) {
        Customer customer = new Customer(
                userId,
                "Aarav Mehta",
                "aarav.mehta@truedue.test",
                "+91-9876543210",
                "XXXX-XXXX-4321",
                LocalDate.of(1994, 5, 14),
                new BigDecimal("75000.00"),
                FIXED_NOW
        );
        ReflectionTestUtils.setField(customer, "id", customerId);
        return customer;
    }
}
