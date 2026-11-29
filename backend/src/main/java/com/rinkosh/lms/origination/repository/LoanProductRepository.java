package com.rinkosh.lms.origination.repository;

import com.rinkosh.lms.origination.entity.LoanProduct;
import com.rinkosh.lms.origination.entity.LoanProductStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LoanProductRepository extends JpaRepository<LoanProduct, Long> {

    List<LoanProduct> findAllByStatusOrderByNameAsc(LoanProductStatus status);

    Optional<LoanProduct> findByIdAndStatus(Long id, LoanProductStatus status);

    boolean existsByCode(String code);
}
