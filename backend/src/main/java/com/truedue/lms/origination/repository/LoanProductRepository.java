package com.truedue.lms.origination.repository;

import com.truedue.lms.origination.entity.LoanProduct;
import com.truedue.lms.origination.entity.LoanProductStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LoanProductRepository extends JpaRepository<LoanProduct, Long> {

    List<LoanProduct> findAllByStatusOrderByNameAsc(LoanProductStatus status);

    List<LoanProduct> findAllByOrderByNameAsc();

    Optional<LoanProduct> findByIdAndStatus(Long id, LoanProductStatus status);

    boolean existsByCode(String code);

    boolean existsByCodeIgnoreCase(String code);
}
