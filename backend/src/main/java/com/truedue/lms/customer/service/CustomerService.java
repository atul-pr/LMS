package com.truedue.lms.customer.service;

import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.common.exception.BadRequestException;
import com.truedue.lms.common.exception.ConflictException;
import com.truedue.lms.common.exception.NotFoundException;
import com.truedue.lms.customer.dto.CreateCustomerProfileRequest;
import com.truedue.lms.customer.dto.CustomerProfileResponse;
import com.truedue.lms.customer.entity.Customer;
import com.truedue.lms.customer.entity.KycStatus;
import com.truedue.lms.customer.repository.CustomerRepository;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages customer profile onboarding and role-scoped profile lookups.
 */
@Service
@RequiredArgsConstructor
public class CustomerService implements CustomerQueryService {

    private static final Set<String> STAFF_VIEW_ROLES = Set.of(
            RoleName.ADMIN.name(),
            RoleName.LOAN_OFFICER.name(),
            RoleName.APPROVER.name()
    );
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "fullName", "email", "kycStatus", "monthlyIncome", "createdAt"
    );

    private final CustomerRepository customerRepository;
    private final Clock clock;

    @Transactional
    public CustomerProfileResponse createOwnProfile(AuthPrincipal principal, CreateCustomerProfileRequest request) {
        requireCustomerRole(principal, "Only customers can create their own profile");
        if (customerRepository.existsByUserId(principal.userId())) {
            throw new ConflictException("CUSTOMER_ALREADY_EXISTS", "Customer profile already exists for this user");
        }
        String normalizedEmail = request.email().trim().toLowerCase();
        if (customerRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("CUSTOMER_EMAIL_EXISTS", "A customer profile with this email already exists");
        }

        Instant now = Instant.now(clock);
        Customer customer = new Customer(
                principal.userId(),
                request.fullName().trim(),
                normalizedEmail,
                request.phone().trim(),
                request.nationalIdMasked().trim(),
                request.dateOfBirth(),
                request.monthlyIncome().setScale(2, RoundingMode.HALF_EVEN),
                now
        );
        return toResponse(customerRepository.save(customer));
    }

    @Transactional(readOnly = true)
    public CustomerProfileResponse getOwnProfile(AuthPrincipal principal) {
        requireCustomerRole(principal, "Only customers can view their own profile via /me");
        Customer customer = customerRepository.findByUserId(principal.userId())
                .orElseThrow(() -> new NotFoundException("Customer profile not found for current user"));
        return toResponse(customer);
    }

    @Transactional(readOnly = true)
    public CustomerProfileResponse getProfileById(Long customerId, AuthPrincipal principal) {
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new NotFoundException("Customer profile not found: " + customerId));

        if (!canViewProfile(customer, principal)) {
            throw new AccessDeniedException("Customers can only view their own profile");
        }

        return toResponse(customer);
    }

    @Transactional(readOnly = true)
    public PagedResponse<CustomerProfileResponse> listCustomers(
            String searchQuery,
            KycStatus kycStatus,
            Pageable pageable
    ) {
        Pageable sanitized = sanitizePageable(pageable);
        Specification<Customer> spec = Specification.where(null);

        if (searchQuery != null && !searchQuery.isBlank()) {
            String escaped = searchQuery.trim().toLowerCase()
                    .replace("\\", "\\\\")
                    .replace("%", "\\%")
                    .replace("_", "\\_");
            String pattern = "%" + escaped + "%";
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.get("fullName")), pattern, '\\'),
                    cb.like(cb.lower(root.get("email")), pattern, '\\')
            ));
        }

        if (kycStatus != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("kycStatus"), kycStatus));
        }

        Page<CustomerProfileResponse> page = customerRepository.findAll(spec, sanitized)
                .map(this::toResponse);
        return PagedResponse.from(page);
    }

    private Pageable sanitizePageable(Pageable pageable) {
        if (pageable.getPageSize() > 100) {
            throw new BadRequestException("INVALID_PAGE_SIZE", "Page size must not exceed 100");
        }
        pageable.getSort().forEach(order -> {
            if (!ALLOWED_SORT_FIELDS.contains(order.getProperty())) {
                throw new BadRequestException("INVALID_SORT_FIELD", "Unsupported sort field: " + order.getProperty());
            }
        });
        Sort sort = pageable.getSort().isSorted() ? pageable.getSort() : Sort.by(Sort.Order.desc("createdAt"));
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort);
    }

    private void requireCustomerRole(AuthPrincipal principal, String denialMessage) {
        if (principal == null || !principal.roles().contains(RoleName.CUSTOMER.name())) {
            throw new AccessDeniedException(denialMessage);
        }
    }

    private boolean canViewProfile(Customer customer, AuthPrincipal principal) {
        if (principal == null) {
            return false;
        }
        boolean isStaffViewer = principal.roles().stream().anyMatch(STAFF_VIEW_ROLES::contains);
        if (isStaffViewer) {
            return true;
        }
        return principal.roles().contains(RoleName.CUSTOMER.name())
                && customer.getUserId().equals(principal.userId());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CustomerSummary> findByUserId(Long userId) {
        return customerRepository.findByUserId(userId).map(this::toSummary);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CustomerSummary> findById(Long customerId) {
        return customerRepository.findById(customerId).map(this::toSummary);
    }

    private CustomerSummary toSummary(Customer customer) {
        return new CustomerSummary(
                customer.getId(),
                customer.getUserId(),
                customer.getFullName(),
                customer.getEmail(),
                customer.getNationalIdMasked(),
                customer.getDateOfBirth(),
                customer.getKycStatus().name(),
                customer.getMonthlyIncome()
        );
    }

    private CustomerProfileResponse toResponse(Customer customer) {
        return new CustomerProfileResponse(
                customer.getId(),
                customer.getUserId(),
                customer.getFullName(),
                customer.getEmail(),
                customer.getPhone(),
                customer.getNationalIdMasked(),
                customer.getDateOfBirth(),
                customer.getMonthlyIncome(),
                customer.getCreditScore(),
                customer.getKycStatus().name(),
                customer.getCreatedAt(),
                customer.getUpdatedAt()
        );
    }
}
