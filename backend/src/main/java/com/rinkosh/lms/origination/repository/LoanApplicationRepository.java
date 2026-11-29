package com.rinkosh.lms.origination.repository;

import com.rinkosh.lms.origination.entity.LoanApplication;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface LoanApplicationRepository
        extends JpaRepository<LoanApplication, Long>, JpaSpecificationExecutor<LoanApplication> {

    @EntityGraph(attributePaths = "product")
    Optional<LoanApplication> findWithProductById(Long id);

    @Override
    @EntityGraph(attributePaths = "product")
    Page<LoanApplication> findAll(Specification<LoanApplication> spec, Pageable pageable);
}
