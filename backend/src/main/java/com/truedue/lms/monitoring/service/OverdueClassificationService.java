package com.truedue.lms.monitoring.service;

import com.truedue.lms.audit.service.AuditService;
import com.truedue.lms.common.outbox.NotificationOutboxEventHandler;
import com.truedue.lms.common.outbox.OutboxService;
import com.truedue.lms.ledger.entity.LedgerAccount;
import com.truedue.lms.ledger.entity.LedgerEntryType;
import com.truedue.lms.ledger.repository.LedgerAccountRepository;
import com.truedue.lms.ledger.service.LedgerService;
import com.truedue.lms.ledger.service.LedgerService.Line;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.monitoring.config.MonitoringProperties;
import com.truedue.lms.monitoring.domain.OverdueClassification;
import com.truedue.lms.monitoring.domain.OverdueClassifier;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Recomputes DPD, overdue classifications, and daily penal interest across active loan accounts
 * in bounded keyset chunks, recording classification history, audit events, and balanced ledger lines.
 */
@Service
@Slf4j
public class OverdueClassificationService {

    static final String PENALTY_RECEIVABLE_CODE = "PENALTY_RECEIVABLE";
    static final String PENALTY_INCOME_CODE = "PENALTY_INCOME";

    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal DAYS_IN_YEAR = BigDecimal.valueOf(365);

    private static final String SELECT_CHUNK_SQL = """
            SELECT
                la.id AS loan_account_id,
                la.account_number,
                la.dpd AS current_dpd,
                la.status AS current_status,
                la.classification AS current_classification,
                la.accrued_penalty,
                la.last_penalty_accrued_date,
                (
                    SELECT MIN(es.due_date)
                    FROM emi_schedule es
                    WHERE es.loan_account_id = la.id
                      AND es.status <> 'PAID'
                ) AS oldest_unpaid_due_date,
                COALESCE((
                    SELECT SUM(es.total_due - es.principal_paid - es.interest_paid)
                    FROM emi_schedule es
                    WHERE es.loan_account_id = la.id
                      AND es.status <> 'PAID'
                      AND es.due_date < ?
                ), 0) AS overdue_amount
            FROM loan_accounts la
            WHERE la.status IN ('ACTIVE', 'DELINQUENT')
              AND la.id > ?
            ORDER BY la.id ASC
            LIMIT ?
            """;

    private static final String UPDATE_LOAN_ACCOUNT_SQL = """
            UPDATE loan_accounts
            SET dpd = ?,
                classification = ?,
                status = ?,
                accrued_penalty = ?,
                last_penalty_accrued_date = ?,
                updated_at = ?
            WHERE id = ?
            """;

    private static final String INSERT_HISTORY_SQL = """
            INSERT INTO loan_classification_history (
                loan_account_id,
                old_classification,
                new_classification,
                dpd,
                classified_date,
                created_at
            ) VALUES (?, ?, ?, ?, ?, ?)
            """;

    private final JdbcTemplate jdbcTemplate;
    private final PlatformTransactionManager transactionManager;
    private final AuditService auditService;
    private final OutboxService outboxService;
    private final MonitoringProperties monitoringProperties;
    private final LedgerAccountRepository ledgerAccountRepository;
    private final LedgerService ledgerService;
    private final Clock clock;

    @Autowired
    public OverdueClassificationService(
            JdbcTemplate jdbcTemplate,
            PlatformTransactionManager transactionManager,
            AuditService auditService,
            OutboxService outboxService,
            MonitoringProperties monitoringProperties,
            LedgerAccountRepository ledgerAccountRepository,
            LedgerService ledgerService,
            Clock clock
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionManager = transactionManager;
        this.auditService = auditService;
        this.outboxService = outboxService;
        this.monitoringProperties = monitoringProperties;
        this.ledgerAccountRepository = ledgerAccountRepository;
        this.ledgerService = ledgerService;
        this.clock = clock;
    }

    public OverdueClassificationService(
            JdbcTemplate jdbcTemplate,
            PlatformTransactionManager transactionManager,
            AuditService auditService,
            OutboxService outboxService,
            MonitoringProperties monitoringProperties,
            Clock clock
    ) {
        this(
                jdbcTemplate,
                transactionManager,
                auditService,
                outboxService,
                monitoringProperties,
                null,
                null,
                clock
        );
    }

    /**
     * Scans all active/delinquent loan accounts in configured chunks (default 1,000 rows).
     */
    public ClassificationRunSummary classifyActiveAccounts() {
        int chunkSize = monitoringProperties.chunkSize();
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        Instant now = Instant.now(clock);

        long lastSeenId = 0L;
        int chunksProcessed = 0;
        int accountsScanned = 0;
        int accountsUpdated = 0;
        int historyRecorded = 0;
        int npaAudited = 0;
        int penaltiesAccrued = 0;

        while (true) {
            long cursor = lastSeenId;
            ChunkResult chunkResult = txTemplate.execute(
                    status -> processChunk(cursor, chunkSize, today, now)
            );
            if (chunkResult == null || chunkResult.scannedCount() == 0) {
                break;
            }
            chunksProcessed++;
            accountsScanned += chunkResult.scannedCount();
            accountsUpdated += chunkResult.updatedCount();
            historyRecorded += chunkResult.historyCount();
            npaAudited += chunkResult.npaAuditCount();
            penaltiesAccrued += chunkResult.penaltyCount();
            lastSeenId = chunkResult.lastSeenId();

            if (chunkResult.scannedCount() < chunkSize) {
                break;
            }
        }

        ClassificationRunSummary summary = new ClassificationRunSummary(
                chunksProcessed,
                accountsScanned,
                accountsUpdated,
                historyRecorded,
                npaAudited,
                penaltiesAccrued
        );
        log.info(
                "Nightly overdue classification finished: chunks={}, scanned={}, updated={}, history={}, npaAudited={}, penaltiesAccrued={}",
                summary.chunksProcessed(),
                summary.accountsScanned(),
                summary.accountsUpdated(),
                summary.historyRecorded(),
                summary.npaAudited(),
                summary.penaltiesAccrued()
        );
        return summary;
    }

    private ChunkResult processChunk(long lastSeenId, int chunkSize, LocalDate today, Instant now) {
        Date todaySql = Date.valueOf(today);
        List<AccountRow> rows = jdbcTemplate.query(
                SELECT_CHUNK_SQL,
                ps -> {
                    ps.setDate(1, todaySql);
                    ps.setLong(2, lastSeenId);
                    ps.setInt(3, chunkSize);
                },
                (rs, rowNum) -> {
                    Date dueSqlDate = rs.getDate("oldest_unpaid_due_date");
                    Date lastPenaltyDate = rs.getDate("last_penalty_accrued_date");
                    BigDecimal accruedPenalty = rs.getBigDecimal("accrued_penalty");
                    BigDecimal overdueAmount = rs.getBigDecimal("overdue_amount");
                    return new AccountRow(
                            rs.getLong("loan_account_id"),
                            rs.getString("account_number"),
                            rs.getInt("current_dpd"),
                            LoanAccountStatus.valueOf(rs.getString("current_status")),
                            OverdueClassification.valueOf(rs.getString("current_classification")),
                            accruedPenalty != null ? accruedPenalty : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                            lastPenaltyDate != null ? lastPenaltyDate.toLocalDate() : null,
                            dueSqlDate != null ? dueSqlDate.toLocalDate() : null,
                            overdueAmount != null ? overdueAmount : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                    );
                }
        );

        if (rows.isEmpty()) {
            return new ChunkResult(lastSeenId, 0, 0, 0, 0, 0);
        }

        List<AccountUpdate> accountUpdates = new ArrayList<>();
        List<HistoryInsert> historyInserts = new ArrayList<>();
        List<NpaTransition> npaTransitions = new ArrayList<>();
        List<PenaltyPosting> penaltyPostings = new ArrayList<>();

        for (AccountRow row : rows) {
            int computedDpd = computeDaysPastDue(row.oldestUnpaidDueDate(), today);
            OverdueClassification newClassification = OverdueClassifier.classify(computedDpd);
            LoanAccountStatus newStatus = computedDpd > 0
                    ? LoanAccountStatus.DELINQUENT
                    : LoanAccountStatus.ACTIVE;

            BigDecimal penaltyCharge = computeDailyPenalty(row, computedDpd, today);
            BigDecimal updatedPenalty = row.accruedPenalty().add(penaltyCharge);
            LocalDate updatedPenaltyDate = penaltyCharge.compareTo(BigDecimal.ZERO) > 0
                    ? today
                    : row.lastPenaltyAccruedDate();

            if (penaltyCharge.compareTo(BigDecimal.ZERO) > 0) {
                penaltyPostings.add(new PenaltyPosting(row.loanAccountId(), row.accountNumber(), penaltyCharge));
            }

            if (computedDpd != row.currentDpd()
                    || newClassification != row.currentClassification()
                    || newStatus != row.currentStatus()
                    || penaltyCharge.compareTo(BigDecimal.ZERO) > 0) {
                accountUpdates.add(new AccountUpdate(
                        row.loanAccountId(),
                        computedDpd,
                        newClassification,
                        newStatus,
                        updatedPenalty,
                        updatedPenaltyDate
                ));
            }

            if (newClassification != row.currentClassification()) {
                historyInserts.add(new HistoryInsert(
                        row.loanAccountId(),
                        row.currentClassification(),
                        newClassification,
                        computedDpd
                ));
                if (newClassification == OverdueClassification.NPA) {
                    npaTransitions.add(new NpaTransition(
                            row.loanAccountId(),
                            row.currentClassification(),
                            row.currentDpd(),
                            computedDpd
                    ));
                }
            }
        }

        if (!accountUpdates.isEmpty()) {
            batchUpdateLoanAccounts(accountUpdates, now);
        }
        if (!historyInserts.isEmpty()) {
            batchInsertHistory(historyInserts, today, now);
        }
        if (!penaltyPostings.isEmpty()) {
            postPenaltyLedgerEntries(penaltyPostings, today);
        }

        for (NpaTransition transition : npaTransitions) {
            Map<String, Object> oldState = Map.of(
                    "classification", transition.oldClassification().name(),
                    "dpd", transition.oldDpd()
            );
            Map<String, Object> newState = Map.of(
                    "classification", OverdueClassification.NPA.name(),
                    "dpd", transition.newDpd(),
                    "classifiedDate", today.toString()
            );
            auditService.record(
                    "LOAN_ACCOUNT",
                    transition.loanAccountId(),
                    "CLASSIFIED_NPA",
                    oldState,
                    newState
            );
            outboxService.enqueue(
                    NotificationOutboxEventHandler.EVENT_ACCOUNT_CLASSIFIED_NPA,
                    transition.loanAccountId(),
                    Map.of(
                            "loanAccountId", transition.loanAccountId(),
                            "oldClassification", transition.oldClassification().name(),
                            "newClassification", OverdueClassification.NPA.name(),
                            "dpd", transition.newDpd(),
                            "classifiedDate", today.toString()
                    )
            );
        }

        long nextCursor = rows.get(rows.size() - 1).loanAccountId();
        return new ChunkResult(
                nextCursor,
                rows.size(),
                accountUpdates.size(),
                historyInserts.size(),
                npaTransitions.size(),
                penaltyPostings.size()
        );
    }

    private BigDecimal computeDailyPenalty(AccountRow row, int computedDpd, LocalDate today) {
        if (computedDpd <= 0 || row.overdueAmount().compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        if (row.lastPenaltyAccruedDate() != null && !row.lastPenaltyAccruedDate().isBefore(today)) {
            return BigDecimal.ZERO;
        }
        BigDecimal annualRate = monitoringProperties.penaltyAnnualRatePercent();
        if (annualRate == null || annualRate.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal dailyRate = annualRate
                .divide(ONE_HUNDRED, MathContext.DECIMAL128)
                .divide(DAYS_IN_YEAR, MathContext.DECIMAL128);
        return row.overdueAmount().multiply(dailyRate, MathContext.DECIMAL128)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private void postPenaltyLedgerEntries(List<PenaltyPosting> postings, LocalDate today) {
        if (ledgerAccountRepository == null || ledgerService == null) {
            return;
        }
        LedgerAccount penaltyReceivable = ledgerAccountRepository.findByCode(PENALTY_RECEIVABLE_CODE)
                .orElseThrow(() -> new IllegalStateException("Required ledger account missing: " + PENALTY_RECEIVABLE_CODE));
        LedgerAccount penaltyIncome = ledgerAccountRepository.findByCode(PENALTY_INCOME_CODE)
                .orElseThrow(() -> new IllegalStateException("Required ledger account missing: " + PENALTY_INCOME_CODE));

        for (PenaltyPosting posting : postings) {
            String ref = "PENALTY-" + posting.accountNumber() + "-" + today;
            ledgerService.postTransaction(ref, List.of(
                    new Line(penaltyReceivable, LedgerEntryType.DEBIT, posting.amount()),
                    new Line(penaltyIncome, LedgerEntryType.CREDIT, posting.amount())
            ));
        }
    }

    private void batchUpdateLoanAccounts(List<AccountUpdate> updates, Instant now) {
        Timestamp updatedAt = Timestamp.from(now);
        jdbcTemplate.batchUpdate(
                UPDATE_LOAN_ACCOUNT_SQL,
                new BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(PreparedStatement ps, int i) throws java.sql.SQLException {
                        AccountUpdate item = updates.get(i);
                        ps.setInt(1, item.dpd());
                        ps.setString(2, item.classification().name());
                        ps.setString(3, item.status().name());
                        ps.setBigDecimal(4, item.accruedPenalty());
                        ps.setDate(5, item.lastPenaltyAccruedDate() != null
                                ? Date.valueOf(item.lastPenaltyAccruedDate())
                                : null);
                        ps.setTimestamp(6, updatedAt);
                        ps.setLong(7, item.loanAccountId());
                    }

                    @Override
                    public int getBatchSize() {
                        return updates.size();
                    }
                }
        );
    }

    private void batchInsertHistory(List<HistoryInsert> inserts, LocalDate classifiedDate, Instant now) {
        Date sqlDate = Date.valueOf(classifiedDate);
        Timestamp createdAt = Timestamp.from(now);
        jdbcTemplate.batchUpdate(
                INSERT_HISTORY_SQL,
                new BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(PreparedStatement ps, int i) throws java.sql.SQLException {
                        HistoryInsert item = inserts.get(i);
                        ps.setLong(1, item.loanAccountId());
                        ps.setString(2, item.oldClassification().name());
                        ps.setString(3, item.newClassification().name());
                        ps.setInt(4, item.dpd());
                        ps.setDate(5, sqlDate);
                        ps.setTimestamp(6, createdAt);
                    }

                    @Override
                    public int getBatchSize() {
                        return inserts.size();
                    }
                }
        );
    }

    private int computeDaysPastDue(LocalDate oldestUnpaidDueDate, LocalDate today) {
        if (oldestUnpaidDueDate == null || !oldestUnpaidDueDate.isBefore(today)) {
            return 0;
        }
        return Math.toIntExact(ChronoUnit.DAYS.between(oldestUnpaidDueDate, today));
    }

    private record AccountRow(
            Long loanAccountId,
            String accountNumber,
            int currentDpd,
            LoanAccountStatus currentStatus,
            OverdueClassification currentClassification,
            BigDecimal accruedPenalty,
            LocalDate lastPenaltyAccruedDate,
            LocalDate oldestUnpaidDueDate,
            BigDecimal overdueAmount
    ) {
    }

    private record AccountUpdate(
            Long loanAccountId,
            int dpd,
            OverdueClassification classification,
            LoanAccountStatus status,
            BigDecimal accruedPenalty,
            LocalDate lastPenaltyAccruedDate
    ) {
    }

    private record PenaltyPosting(Long loanAccountId, String accountNumber, BigDecimal amount) {
    }

    private record HistoryInsert(
            Long loanAccountId,
            OverdueClassification oldClassification,
            OverdueClassification newClassification,
            int dpd
    ) {
    }

    private record NpaTransition(
            Long loanAccountId,
            OverdueClassification oldClassification,
            int oldDpd,
            int newDpd
    ) {
    }

    private record ChunkResult(
            long lastSeenId,
            int scannedCount,
            int updatedCount,
            int historyCount,
            int npaAuditCount,
            int penaltyCount
    ) {
    }

    public record ClassificationRunSummary(
            int chunksProcessed,
            int accountsScanned,
            int accountsUpdated,
            int historyRecorded,
            int npaAudited,
            int penaltiesAccrued
    ) {
    }
}
