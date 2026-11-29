package com.rinkosh.lms.customer.repository;

import com.rinkosh.lms.customer.entity.Customer;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    Optional<Customer> findByUserId(Long userId);

    boolean existsByUserId(Long userId);

    boolean existsByEmailIgnoreCase(String email);
}
