package com.truedue.lms.origination.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.truedue.lms.audit.service.AuditService;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.common.dto.KeysetPageResponse;
import com.truedue.lms.common.dto.PagedResponse;
import com.truedue.lms.common.outbox.OutboxService;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.integration.CreditScoreService;
import com.truedue.lms.integration.KycService;
import com.truedue.lms.loanaccount.dto.LoanAccountResponse;
import com.truedue.lms.loanaccount.entity.LoanAccount;
import com.truedue.lms.loanaccount.repository.EmiInstallmentRepository;
import com.truedue.lms.loanaccount.repository.LoanAccountRepository;
import com.truedue.lms.loanaccount.service.LoanAccountService;
import com.truedue.lms.origination.dto.LoanApplicationResponse;
import com.truedue.lms.origination.entity.LoanApplication;
import com.truedue.lms.origination.entity.LoanProduct;
import com.truedue.lms.origination.entity.LoanProductStatus;
import com.truedue.lms.origination.repository.LoanApplicationRepository;
import com.truedue.lms.origination.repository.LoanProductRepository;
import com.truedue.lms.origination.statemachine.LoanStateMachine;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Properties;
import java.util.Set;
import javax.sql.DataSource;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@SpringJUnitConfig(classes = ListEndpointQueryCountTest.Config.class)
class ListEndpointQueryCountTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-11-29T12:00:00Z");

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private LoanProductRepository loanProductRepository;

    @Autowired
    private LoanApplicationRepository loanApplicationRepository;

    @Autowired
    private LoanAccountRepository loanAccountRepository;

    @Autowired
    private LoanApplicationService loanApplicationService;

    @Autowired
    private LoanAccountService loanAccountService;

    @BeforeEach
    void seedTwentyItems() {
        loanAccountRepository.deleteAll();
        loanApplicationRepository.deleteAll();
        loanProductRepository.deleteAll();

        LoanProduct product = loanProductRepository.save(new LoanProduct(
                "PL-TEST",
                "Personal Loan",
                new BigDecimal("1000.00"),
                new BigDecimal("100000.00"),
                new BigDecimal("12.0000"),
                new BigDecimal("1.0000"),
                6,
                36,
                LoanProductStatus.ACTIVE,
                FIXED_NOW
        ));

        for (int i = 1; i <= 25; i++) {
            LoanApplication app = loanApplicationRepository.save(new LoanApplication(
                    "APP-N1-" + i,
                    100L + (i % 5),
                    product,
                    new BigDecimal("25000.00"),
                    12,
                    "Working capital",
                    FIXED_NOW.plusSeconds(i)
            ));
            loanAccountRepository.save(new LoanAccount(
                    "LN-N1-" + i,
                    app.getId(),
                    app.getCustomerId(),
                    product.getId(),
                    new BigDecimal("25000.00"),
                    new BigDecimal("12.0000"),
                    12,
                    new BigDecimal("1600.00"),
                    LocalDate.of(2026, 12, 29),
                    FIXED_NOW.plusSeconds(i)
            ));
        }
    }

    @Test
    void listApplicationsAndListAccountsExecuteConstantBoundedSqlWithZeroNPlusOne() {
        Statistics stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        AuthPrincipal officer = new AuthPrincipal(201L, "officer@truedue.test", Set.of(RoleName.LOAN_OFFICER.name()));

        stats.clear();
        PagedResponse<LoanApplicationResponse> appsPage = loanApplicationService.list(
                officer,
                null,
                PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt"))
        );
        long applicationQueries = stats.getPrepareStatementCount();

        assertThat(appsPage.content()).hasSize(20);
        // @EntityGraph joins loan_products cleanly: 1 page SELECT + 1 COUNT (never 1 + 20)
        assertThat(applicationQueries).isLessThanOrEqualTo(2L);

        stats.clear();
        PagedResponse<LoanAccountResponse> accountsPage = loanAccountService.listAccounts(
                officer,
                null,
                PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt"))
        );
        long accountQueries = stats.getPrepareStatementCount();

        assertThat(accountsPage.content()).hasSize(20);
        assertThat(accountQueries).isLessThanOrEqualTo(2L);

        // Keyset cursor pagination executes only 1 SQL SELECT (no COUNT(*)) and walks cleanly without overlap
        stats.clear();
        KeysetPageResponse<LoanAccountResponse> cursorPage1 = loanAccountService.listAccountsCursor(
                officer, null, null, 20
        );
        long cursorQueries = stats.getPrepareStatementCount();
        assertThat(cursorQueries).isEqualTo(1L);
        assertThat(cursorPage1.hasNext()).isTrue();
        assertThat(cursorPage1.nextCursor()).isNotBlank();
        assertThat(cursorPage1.content()).hasSize(20);

        KeysetPageResponse<LoanAccountResponse> cursorPage2 = loanAccountService.listAccountsCursor(
                officer, null, cursorPage1.nextCursor(), 20
        );
        assertThat(cursorPage2.hasNext()).isFalse();
        assertThat(cursorPage2.content()).hasSize(5);
        assertThat(cursorPage2.content())
                .extracting(LoanAccountResponse::id)
                .doesNotContainAnyElementsOf(
                        cursorPage1.content().stream().map(LoanAccountResponse::id).toList()
                );
    }

    @Configuration
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = {LoanApplicationRepository.class, LoanAccountRepository.class})
    static class Config {

        @Bean(destroyMethod = "close")
        DataSource dataSource() {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl("jdbc:h2:mem:nplus1_query_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
            config.setDriverClassName("org.h2.Driver");
            config.setUsername("sa");
            config.setPassword("");
            return new HikariDataSource(config);
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
            HibernateJpaVendorAdapter vendorAdapter = new HibernateJpaVendorAdapter();
            vendorAdapter.setGenerateDdl(true);
            Properties props = new Properties();
            props.setProperty("hibernate.hbm2ddl.auto", "create-drop");
            props.setProperty("hibernate.dialect", "org.hibernate.dialect.H2Dialect");
            props.setProperty("hibernate.generate_statistics", "true");
            props.setProperty("hibernate.default_batch_fetch_size", "20");

            LocalContainerEntityManagerFactoryBean emf = new LocalContainerEntityManagerFactoryBean();
            emf.setDataSource(dataSource);
            emf.setPackagesToScan(
                    LoanApplication.class.getPackageName(),
                    LoanAccount.class.getPackageName()
            );
            emf.setJpaVendorAdapter(vendorAdapter);
            emf.setJpaProperties(props);
            return emf;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory emf) {
            return new JpaTransactionManager(emf);
        }

        @Bean
        Clock clock() {
            return Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        }

        @Bean
        CustomerQueryService customerQueryService() {
            return mock(CustomerQueryService.class);
        }

        @Bean
        LoanStateMachine loanStateMachine() {
            return mock(LoanStateMachine.class);
        }

        @Bean
        KycService kycService() {
            return mock(KycService.class);
        }

        @Bean
        CreditScoreService creditScoreService() {
            return mock(CreditScoreService.class);
        }

        @Bean
        AuditService auditService() {
            return mock(AuditService.class);
        }

        @Bean
        OutboxService outboxService() {
            return mock(OutboxService.class);
        }

        @Bean
        LoanApplicationService loanApplicationService(
                LoanApplicationRepository loanApplicationRepository,
                LoanProductRepository loanProductRepository,
                CustomerQueryService customerQueryService,
                LoanStateMachine loanStateMachine,
                KycService kycService,
                CreditScoreService creditScoreService,
                AuditService auditService,
                OutboxService outboxService,
                Clock clock
        ) {
            return new LoanApplicationService(
                    loanApplicationRepository,
                    loanProductRepository,
                    customerQueryService,
                    loanStateMachine,
                    kycService,
                    creditScoreService,
                    auditService,
                    outboxService,
                    clock
            );
        }

        @Bean
        LoanAccountService loanAccountService(
                LoanAccountRepository loanAccountRepository,
                EmiInstallmentRepository emiInstallmentRepository,
                CustomerQueryService customerQueryService
        ) {
            return new LoanAccountService(
                    loanAccountRepository,
                    emiInstallmentRepository,
                    customerQueryService
            );
        }
    }
}
