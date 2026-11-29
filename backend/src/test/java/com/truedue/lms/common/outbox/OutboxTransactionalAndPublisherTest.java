package com.truedue.lms.common.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.truedue.lms.audit.service.AuditService;
import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.auth.security.AuthPrincipal;
import com.truedue.lms.customer.service.CustomerQueryService;
import com.truedue.lms.ledger.entity.LedgerAccount;
import com.truedue.lms.ledger.entity.LedgerAccountType;
import com.truedue.lms.ledger.repository.LedgerAccountRepository;
import com.truedue.lms.ledger.service.LedgerService;
import com.truedue.lms.loanaccount.dto.CreateRepaymentRequest;
import com.truedue.lms.loanaccount.entity.EmiInstallment;
import com.truedue.lms.loanaccount.entity.LoanAccount;
import com.truedue.lms.loanaccount.entity.PaymentMethod;
import com.truedue.lms.loanaccount.repository.EmiInstallmentRepository;
import com.truedue.lms.loanaccount.repository.IdempotencyRecordRepository;
import com.truedue.lms.loanaccount.repository.LoanAccountRepository;
import com.truedue.lms.loanaccount.repository.RepaymentRepository;
import com.truedue.lms.loanaccount.service.RepaymentService;
import com.truedue.lms.common.outbox.OutboxPublisherService.PublishBatchResult;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@SpringJUnitConfig(classes = OutboxTransactionalAndPublisherTest.Config.class)
class OutboxTransactionalAndPublisherTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-11-29T12:00:00Z");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private OutboxService outboxService;

    @Autowired
    private OutboxPublisherService outboxPublisherService;

    @Autowired
    private RepaymentService repaymentService;

    @Autowired
    private LoanAccountRepository loanAccountRepository;

    @Autowired
    private EmiInstallmentRepository emiInstallmentRepository;

    @Autowired
    private RepaymentRepository repaymentRepository;

    @Autowired
    private IdempotencyRecordRepository idempotencyRecordRepository;

    @Autowired
    private LedgerAccountRepository ledgerAccountRepository;

    @Autowired
    private LedgerService ledgerService;

    @Autowired
    private AuditService auditService;

    @Autowired
    private RecordingEventHandler recordingEventHandler;

    @BeforeEach
    void resetAll() {
        jdbcTemplate.execute("DELETE FROM outbox_events");
        idempotencyRecordRepository.deleteAll();
        repaymentRepository.deleteAll();
        emiInstallmentRepository.deleteAll();
        loanAccountRepository.deleteAll();
        ledgerAccountRepository.deleteAll();
        reset(ledgerService, auditService);
        recordingEventHandler.reset();
        when(ledgerService.postTransaction(anyString(), anyList())).thenReturn(List.of());
    }

    @Test
    void writesOutboxRowWithRepaymentAndLeavesNoRowOnTransactionRollback() {
        ledgerAccountRepository.saveAll(List.of(
                new LedgerAccount("CASH", "Cash", LedgerAccountType.ASSET, null, FIXED_NOW),
                new LedgerAccount("LOAN_RECEIVABLE", "Receivable", LedgerAccountType.ASSET, null, FIXED_NOW),
                new LedgerAccount("INTEREST_INCOME", "Interest Income", LedgerAccountType.INCOME, null, FIXED_NOW)
        ));

        LoanAccount account = loanAccountRepository.save(new LoanAccount(
                "LN-OUTBOX-1", 10L, 20L, 30L,
                new BigDecimal("500.00"), new BigDecimal("12.0000"), 1,
                new BigDecimal("50.00"), LocalDate.of(2026, 12, 29), FIXED_NOW
        ));
        emiInstallmentRepository.save(new EmiInstallment(
                account.getId(), 1, LocalDate.of(2026, 12, 29),
                new BigDecimal("500.00"), new BigDecimal("50.00"), new BigDecimal("550.00"), FIXED_NOW
        ));

        AuthPrincipal staff = new AuthPrincipal(900L, "officer@truedue.test", Set.of(RoleName.LOAN_OFFICER.name()));
        repaymentService.recordRepayment(
                account.getId(),
                "outbox-pay-1",
                new CreateRepaymentRequest(new BigDecimal("100.00"), PaymentMethod.UPI),
                staff
        );

        List<Map<String, Object>> afterCommit = jdbcTemplate.queryForList(
                "SELECT event_type, aggregate_id, status, retry_count FROM outbox_events"
        );
        assertThat(afterCommit).hasSize(1);
        assertThat(afterCommit.get(0).get("event_type")).isEqualTo(NotificationOutboxEventHandler.EVENT_REPAYMENT_RECEIVED);
        assertThat(afterCommit.get(0).get("aggregate_id")).isEqualTo(String.valueOf(account.getId()));
        assertThat(afterCommit.get(0).get("status")).isEqualTo("PENDING");
        assertThat(afterCommit.get(0).get("retry_count")).isEqualTo(0);

        // Now force a rollback after OutboxService/Repayment work: outbox row must be rolled back too.
        doThrow(new IllegalStateException("Audit failure")).when(auditService)
                .record(anyString(), org.mockito.ArgumentMatchers.any(), anyString(),
                        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

        assertThatThrownBy(() -> repaymentService.recordRepayment(
                account.getId(),
                "outbox-pay-2-rollback",
                new CreateRepaymentRequest(new BigDecimal("100.00"), PaymentMethod.UPI),
                staff
        )).isInstanceOf(IllegalStateException.class);

        Integer rowCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM outbox_events", Integer.class);
        assertThat(rowCount).isEqualTo(1);
    }

    @Test
    void publisherMarksDoneOnSuccessAndMarksFailedAfterFiveRetries() {
        outboxService.enqueue(NotificationOutboxEventHandler.EVENT_LOAN_APPROVED, 55L, Map.of("applicationId", 55L));
        outboxService.enqueue("FAILING_EVENT", 77L, Map.of("test", true));

        recordingEventHandler.failFor("FAILING_EVENT");

        for (int attempt = 1; attempt <= 4; attempt++) {
            PublishBatchResult result = outboxPublisherService.publishPendingBatch();
            if (attempt == 1) {
                assertThat(result).isEqualTo(new PublishBatchResult(2, 1, 1, 0));
            } else {
                assertThat(result).isEqualTo(new PublishBatchResult(1, 0, 1, 0));
            }
        }

        Map<String, Object> beforeFifth = jdbcTemplate.queryForMap(
                "SELECT status, retry_count FROM outbox_events WHERE event_type = 'FAILING_EVENT'"
        );
        assertThat(beforeFifth.get("status")).isEqualTo("PENDING");
        assertThat(beforeFifth.get("retry_count")).isEqualTo(4);

        PublishBatchResult fifth = outboxPublisherService.publishPendingBatch();
        assertThat(fifth).isEqualTo(new PublishBatchResult(1, 0, 0, 1));

        Map<String, Object> failedRow = jdbcTemplate.queryForMap(
                "SELECT status, retry_count, processed_at FROM outbox_events WHERE event_type = 'FAILING_EVENT'"
        );
        assertThat(failedRow.get("status")).isEqualTo("FAILED");
        assertThat(failedRow.get("retry_count")).isEqualTo(5);
        assertThat(failedRow.get("processed_at")).isNotNull();

        Map<String, Object> doneRow = jdbcTemplate.queryForMap(
                "SELECT status, processed_at FROM outbox_events WHERE event_type = ?",
                NotificationOutboxEventHandler.EVENT_LOAN_APPROVED
        );
        assertThat(doneRow.get("status")).isEqualTo("DONE");
        assertThat(doneRow.get("processed_at")).isNotNull();

        // Sixth run picks nothing.
        assertThat(outboxPublisherService.publishPendingBatch())
                .isEqualTo(new PublishBatchResult(0, 0, 0, 0));
    }

    @Test
    void twoConcurrentPublishersNeverProcessTheSameRowTwice() throws Exception {
        for (int i = 1; i <= 8; i++) {
            outboxService.enqueue(NotificationOutboxEventHandler.EVENT_LOAN_APPROVED, (long) i, Map.of("seq", i));
        }

        CountDownLatch firstBatchEntered = new CountDownLatch(1);
        CountDownLatch releaseFirstBatch = new CountDownLatch(1);
        AtomicBoolean pausedOnce = new AtomicBoolean(false);
        CopyOnWriteArrayList<Long> threadAIds = new CopyOnWriteArrayList<>();
        CopyOnWriteArrayList<Long> threadBIds = new CopyOnWriteArrayList<>();

        recordingEventHandler.setHook(event -> {
            if (Thread.currentThread().getName().contains("pub-A")) {
                threadAIds.add(event.id());
                if (pausedOnce.compareAndSet(false, true)) {
                    firstBatchEntered.countDown();
                    try {
                        releaseFirstBatch.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(ex);
                    }
                }
            } else {
                threadBIds.add(event.id());
            }
        });

        ExecutorService pool = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r);
            t.setName(pausedOnce.get() ? "pub-B" : "pub-A");
            return t;
        });

        try {
            Future<PublishBatchResult> futureA = pool.submit(() -> {
                Thread.currentThread().setName("pub-A");
                return outboxPublisherService.publishPendingBatch();
            });

            assertThat(firstBatchEntered.await(5, TimeUnit.SECONDS)).isTrue();

            Future<PublishBatchResult> futureB = pool.submit(() -> {
                Thread.currentThread().setName("pub-B");
                return outboxPublisherService.publishPendingBatch();
            });

            PublishBatchResult resultB = futureB.get(5, TimeUnit.SECONDS);
            releaseFirstBatch.countDown();
            PublishBatchResult resultA = futureA.get(10, TimeUnit.SECONDS);

            // While A holds its lock, B never processes any row claimed by A (zero duplicates).
            assertThat(resultA.claimed()).isEqualTo(4);
            assertThat(threadAIds).hasSize(4);
            assertThat(java.util.Collections.disjoint(threadAIds, threadBIds)).isTrue();

            // Drain any rows skipped during concurrent execution (remaining rows on H2/Postgres).
            int remainingClaimed = resultA.claimed() + resultB.claimed();
            while (remainingClaimed < 8) {
                PublishBatchResult drain = outboxPublisherService.publishPendingBatch();
                if (drain.claimed() == 0) {
                    break;
                }
                remainingClaimed += drain.claimed();
            }

            List<Long> allHandled = recordingEventHandler.handledIds();
            assertThat(allHandled).hasSize(8);
            assertThat(Set.copyOf(allHandled)).hasSize(8);

            Integer doneCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM outbox_events WHERE status = 'DONE'",
                    Integer.class
            );
            assertThat(doneCount).isEqualTo(8);
        } finally {
            pool.shutdownNow();
        }
    }

    static class RecordingEventHandler implements OutboxEventHandler {

        private final CopyOnWriteArrayList<Long> handled = new CopyOnWriteArrayList<>();
        private volatile String failingType;
        private volatile java.util.function.Consumer<OutboxEvent> hook;

        void reset() {
            handled.clear();
            failingType = null;
            hook = null;
        }

        void failFor(String eventType) {
            this.failingType = eventType;
        }

        void setHook(java.util.function.Consumer<OutboxEvent> hook) {
            this.hook = hook;
        }

        List<Long> handledIds() {
            return List.copyOf(handled);
        }

        @Override
        public boolean supports(String eventType) {
            return true;
        }

        @Override
        public void handle(OutboxEvent event) {
            if (failingType != null && failingType.equals(event.eventType())) {
                throw new IllegalStateException("Simulated handler failure for " + event.eventType());
            }
            if (hook != null) {
                hook.accept(event);
            }
            handled.add(event.id());
        }
    }

    @Configuration
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = {LoanAccountRepository.class, LedgerAccountRepository.class})
    static class Config {

        @Bean(destroyMethod = "close")
        DataSource dataSource() {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl("jdbc:h2:mem:outbox_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
            config.setDriverClassName("org.h2.Driver");
            config.setUsername("sa");
            config.setPassword("");
            config.setMaximumPoolSize(10);
            DataSource ds = new HikariDataSource(config);

            JdbcTemplate init = new JdbcTemplate(ds);
            init.execute("""
                    CREATE TABLE IF NOT EXISTS outbox_events (
                        id           BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                        event_type   VARCHAR(80) NOT NULL,
                        aggregate_id VARCHAR(80) NOT NULL,
                        payload      TEXT NOT NULL,
                        status       VARCHAR(20) NOT NULL DEFAULT 'PENDING',
                        retry_count  INTEGER NOT NULL DEFAULT 0,
                        created_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
                        processed_at TIMESTAMP WITH TIME ZONE
                    )
                    """);
            return ds;
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
            HibernateJpaVendorAdapter vendorAdapter = new HibernateJpaVendorAdapter();
            vendorAdapter.setGenerateDdl(true);
            Properties props = new Properties();
            props.setProperty("hibernate.hbm2ddl.auto", "create-drop");
            props.setProperty("hibernate.dialect", "org.hibernate.dialect.H2Dialect");

            LocalContainerEntityManagerFactoryBean emf = new LocalContainerEntityManagerFactoryBean();
            emf.setDataSource(dataSource);
            emf.setPackagesToScan(
                    LoanAccount.class.getPackageName(),
                    LedgerAccount.class.getPackageName()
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
        JdbcTemplate jdbcTemplate(DataSource dataSource) {
            return new JdbcTemplate(dataSource);
        }

        @Bean
        Clock clock() {
            return Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper().registerModule(new JavaTimeModule());
        }

        @Bean
        OutboxProperties outboxProperties() {
            return new OutboxProperties(5000L, 4, 5);
        }

        @Bean
        OutboxService outboxService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper, Clock clock) {
            return new OutboxService(jdbcTemplate, objectMapper, clock);
        }

        @Bean
        RecordingEventHandler recordingEventHandler() {
            return new RecordingEventHandler();
        }

        @Bean
        OutboxPublisherService outboxPublisherService(
                JdbcTemplate jdbcTemplate,
                List<OutboxEventHandler> handlers,
                OutboxProperties outboxProperties,
                Clock clock
        ) {
            return new OutboxPublisherService(jdbcTemplate, handlers, outboxProperties, clock);
        }

        @Bean
        CustomerQueryService customerQueryService() {
            return mock(CustomerQueryService.class);
        }

        @Bean
        LedgerService ledgerService() {
            return mock(LedgerService.class);
        }

        @Bean
        AuditService auditService() {
            return mock(AuditService.class);
        }

        @Bean
        RepaymentService repaymentService(
                LoanAccountRepository loanAccountRepository,
                EmiInstallmentRepository emiInstallmentRepository,
                RepaymentRepository repaymentRepository,
                IdempotencyRecordRepository idempotencyRecordRepository,
                CustomerQueryService customerQueryService,
                LedgerAccountRepository ledgerAccountRepository,
                LedgerService ledgerService,
                AuditService auditService,
                OutboxService outboxService,
                ObjectMapper objectMapper,
                Clock clock
        ) {
            return new RepaymentService(
                    loanAccountRepository,
                    emiInstallmentRepository,
                    repaymentRepository,
                    idempotencyRecordRepository,
                    customerQueryService,
                    ledgerAccountRepository,
                    ledgerService,
                    auditService,
                    outboxService,
                    objectMapper,
                    clock
            );
        }
    }
}
