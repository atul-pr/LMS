package com.rinkosh.lms.origination.seed;

import com.rinkosh.lms.origination.entity.LoanProduct;
import com.rinkosh.lms.origination.entity.LoanProductStatus;
import com.rinkosh.lms.origination.repository.LoanProductRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("dev")
@RequiredArgsConstructor
public class DevLoanProductSeeder implements ApplicationRunner {

    private final LoanProductRepository loanProductRepository;
    private final Clock clock;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Instant now = Instant.now(clock);
        List<LoanProduct> samples = List.of(
                new LoanProduct(
                        "PL-STD",
                        "Personal Loan Standard",
                        new BigDecimal("10000.00"),
                        new BigDecimal("500000.00"),
                        new BigDecimal("12.5000"),
                        new BigDecimal("1.5000"),
                        6,
                        60,
                        LoanProductStatus.ACTIVE,
                        now
                ),
                new LoanProduct(
                        "SME-WC",
                        "SME Working Capital",
                        new BigDecimal("50000.00"),
                        new BigDecimal("2500000.00"),
                        new BigDecimal("14.2500"),
                        new BigDecimal("2.0000"),
                        12,
                        48,
                        LoanProductStatus.ACTIVE,
                        now
                )
        );

        for (LoanProduct product : samples) {
            if (!loanProductRepository.existsByCode(product.getCode())) {
                loanProductRepository.save(product);
            }
        }
    }
}
