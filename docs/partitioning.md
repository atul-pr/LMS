# Ledger Partitioning Design (`ledger_entries` by Date)

> Design specification only — not implemented in Flyway migrations yet.

## 1. Why Partition `ledger_entries`
`ledger_entries` is append-only and grows proportionally with every disbursement, EMI repayment (`2–3` rows per payment), fee, and reversal. At multi-million row scale, B-Tree indexes on `(ledger_account_id, entry_timestamp)` exceed shared buffer RAM, slowing statement queries, nightly reconciliations, and `VACUUM` passes. Range partitioning by date keeps active hot-month indexes small in memory and allows instant, zero-vacuum archival of old fiscal periods.

## 2. Partition Key & PostgreSQL Primary Key Constraint Rule
PostgreSQL declarative partitioning enforces that **every `PRIMARY KEY` or `UNIQUE` constraint on a partitioned table must include all partition key columns**.

- **Partition key:** `entry_timestamp` (`TIMESTAMPTZ NOT NULL DEFAULT NOW()`), matching how accounting/ledger statements filter by ledger posting time.
- **Primary key adjustment:** Change from `PRIMARY KEY (id)` to composite **`PRIMARY KEY (id, entry_timestamp)`**.
- **Referential integrity check:** In TrueDue's schema (`V4`), no child table holds a foreign key referencing `ledger_entries (id)` (references point outward from `ledger_entries` to `ledger_accounts`, `loan_accounts`, and `repayments`), so switching `PRIMARY KEY` to `(id, entry_timestamp)` requires no downstream FK refactoring. Outbound FKs remain valid on PostgreSQL 12+.

## 3. Target Declarative Range Partition DDL (PostgreSQL 16)

```sql
CREATE TABLE ledger_entries (
    id                BIGINT GENERATED ALWAYS AS IDENTITY,
    transaction_ref   VARCHAR(64)    NOT NULL,
    ledger_account_id BIGINT         NOT NULL REFERENCES ledger_accounts (id) ON DELETE RESTRICT,
    loan_account_id   BIGINT         REFERENCES loan_accounts (id) ON DELETE RESTRICT,
    repayment_id      BIGINT         REFERENCES repayments (id) ON DELETE RESTRICT,
    entry_type        VARCHAR(10)    NOT NULL,
    amount            NUMERIC(19, 2) NOT NULL,
    description       VARCHAR(255)   NOT NULL,
    entry_timestamp   TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    created_at        TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    PRIMARY KEY (id, entry_timestamp),
    CONSTRAINT chk_ledger_entries_type CHECK (entry_type IN ('DEBIT', 'CREDIT')),
    CONSTRAINT chk_ledger_entries_amount CHECK (amount > 0)
) PARTITION BY RANGE (entry_timestamp);

-- Monthly child partitions (aligned to UTC month boundaries)
CREATE TABLE ledger_entries_2026_11
    PARTITION OF ledger_entries
    FOR VALUES FROM ('2026-11-01 00:00:00+00') TO ('2026-12-01 00:00:00+00');

CREATE TABLE ledger_entries_2026_12
    PARTITION OF ledger_entries
    FOR VALUES FROM ('2026-12-01 00:00:00+00') TO ('2027-01-01 00:00:00+00');

-- Safety catch-all so inserts never fail if pre-creation lags
CREATE TABLE ledger_entries_default
    PARTITION OF ledger_entries DEFAULT;

-- Local partitioned indexes created automatically on every partition
CREATE INDEX idx_ledger_entries_account_ts
    ON ledger_entries (ledger_account_id, entry_timestamp DESC);
CREATE INDEX idx_ledger_entries_tx_ref
    ON ledger_entries (transaction_ref, entry_timestamp);
```

## 4. Query Impact & Partition Pruning
- **Date-bounded queries (`WHERE entry_timestamp >= ? AND entry_timestamp < ?`):** PostgreSQL planner prunes unrelated months at planning time (or execution time for prepared statements), touching only the 1–2 relevant monthly child tables.
- **Unbounded lookups (`WHERE transaction_ref = ?` or `WHERE loan_account_id = ?` without `entry_timestamp`):** Scan all existing partitions' local indexes; keeping retention bounded (e.g., 12–24 online months) or passing an `entry_timestamp >= account.disbursedAt` predicate preserves partition pruning.

## 5. Operational Lifecycle & Migration Strategy
1. **Partition pre-creation:** Create upcoming monthly partitions (`T + 1` to `T + 3` months) via `pg_partman` or a monthly ShedLock-guarded maintenance job so rows never land in `ledger_entries_default`.
2. **Online archival:** Move closed fiscal years off primary SSD cleanly with zero `DELETE` bloat:
   ```sql
   ALTER TABLE ledger_entries DETACH PARTITION ledger_entries_2024_01 CONCURRENTLY;
   ```
   Export to cold object storage (Parquet/CSV) and archive or drop the detached standalone table.
3. **Cutover on an existing live table:** Create `ledger_entries_partitioned`, backfill historical months in batches, swap table names inside a short `LOCK TABLE` transaction (or via logical replication / dual-write trigger), and point the `IDENTITY` sequence past `MAX(id)`.
