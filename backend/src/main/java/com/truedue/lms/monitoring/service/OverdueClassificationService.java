package com.truedue.lms.monitoring.service;

import com.truedue.lms.audit.service.AuditService;
import com.truedue.lms.common.outbox.NotificationOutboxEventHandler;
import com.truedue.lms.common.outbox.OutboxService;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.monitoring.config.MonitoringProperties;
import com.truedue.lms.monitoring.domain.OverdueClassification;
import com.truedue.lms.monitoring.domain.OverdueClassifier;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Recomputes DPD and overdue classifications across active loan accounts in bounded keyset chunks
 * using JDBC batch updates, recording classification history and NPA audit events.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OverdueClassificationService {

    private static final String SELECT_CHUNK_SQL = """
            SELECT
                la.id AS loan_account_id,
                la.dpd AS current_dpd,
                la.status AS current_status,
                la.classification AS current_classification,
                (
                    SELECT MIN(es.due_date)
                    FROM emi_schedule es
                    WHERE es.loan_account_id = la.id
                      AND es.status <> 'PAID'
                ) AS oldest_unpaid_due_date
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
    private final Clock clock;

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
                npaAudited
        );
        log.info(
                "Nightly overdue classification finished: chunks={}, scanned={}, updated={}, history={}, npaAudited={}",
                summary.chunksProcessed(),
                summary.accountsScanned(),
                summary.accountsUpdated(),
                summary.historyRecorded(),
                summary.npaAudited()
        );
        return summary;
    }

    private ChunkResult processChunk(long lastSeenId, int chunkSize, LocalDate today, Instant now) {
        List<AccountRow> rows = jdbcTemplate.query(
                SELECT_CHUNK_SQL,
                ps -> {
                    ps.setLong(1, lastSeenId);
                    ps.setInt(2, chunkSize);
                },
                (rs, rowNum) -> {
                    Date dueSqlDate = rs.getDate("oldest_unpaid_due_date");
                    return new AccountRow(
                            rs.getLong("loan_account_id"),
                            rs.getInt("current_dpd"),
                            LoanAccountStatus.valueOf(rs.getString("current_status")),
                            OverdueClassification.valueOf(rs.getString("current_classification")),
                            dueSqlDate != null ? dueSqlDate.toLocalDate() : null
                    );
                }
        );

        if (rows.isEmpty()) {
            return new ChunkResult(lastSeenId, 0, 0, 0, 0);
        }

        List<AccountUpdate> accountUpdates = new ArrayList<>();
        List<HistoryInsert> historyInserts = new ArrayList<>();
        List<NpaTransition> npaTransitions = new ArrayList<>();

        for (AccountRow row : rows) {
            int computedDpd = computeDaysPastDue(row.oldestUnpaidDueDate(), today);
            OverdueClassification newClassification = OverdueClassifier.classify(computedDpd);
            LoanAccountStatus newStatus = computedDpd > 0
                    ? LoanAccountStatus.DELINQUENT
                    : LoanAccountStatus.ACTIVE;

            if (computedDpd != row.currentDpd()
                    || newClassification != row.currentClassification()
                    || newStatus != row.currentStatus()) {
                accountUpdates.add(new AccountUpdate(
                        row.loanAccountId(),
                        computedDpd,
                        newClassification,
                        newStatus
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
                npaTransitions.size()
        );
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
                        ps.setTimestamp(4, updatedAt);
                        ps.setLong(5, item.loanAccountId());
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
            int currentDpd,
            LoanAccountStatus currentStatus,
            OverdueClassification currentClassification,
            LocalDate oldestUnpaidDueDate
    ) {
    }

    private record AccountUpdate(
            Long loanAccountId,
            int dpd,
            OverdueClassification classification,
            LoanAccountStatus status
    ) {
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
            int npaAuditCount
    ) {
    }

    public record ClassificationRunSummary(
            int chunksProcessed,
            int accountsScanned,
            int accountsUpdated,
            int historyRecorded,
            int npaAudited
    ) {
    }
}
