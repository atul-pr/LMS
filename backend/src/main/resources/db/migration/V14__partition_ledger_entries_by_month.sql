-- Phase 8C: Convert ledger_entries to PostgreSQL declarative monthly RANGE partitioning on entry_timestamp
-- following docs/partitioning.md.

CREATE TABLE ledger_entries_partitioned (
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

-- Pre-create UTC monthly child partitions covering historical/current windows (2025-01 through 2027-12)
-- plus rolling +-18 months relative to migration execution time.
DO $$
DECLARE
    start_month DATE := LEAST(DATE '2025-01-01', (date_trunc('month', (NOW() AT TIME ZONE 'UTC')) - INTERVAL '6 months')::DATE);
    end_month   DATE := GREATEST(DATE '2027-12-01', (date_trunc('month', (NOW() AT TIME ZONE 'UTC')) + INTERVAL '18 months')::DATE);
    cur_month   DATE := start_month;
    next_month  DATE;
    part_name   TEXT;
    from_bound  TIMESTAMPTZ;
    to_bound    TIMESTAMPTZ;
BEGIN
    WHILE cur_month <= end_month LOOP
        next_month := (cur_month + INTERVAL '1 month')::DATE;
        part_name := 'ledger_entries_' || to_char(cur_month, 'YYYY_MM');
        from_bound := (cur_month::TIMESTAMP AT TIME ZONE 'UTC');
        to_bound := (next_month::TIMESTAMP AT TIME ZONE 'UTC');

        EXECUTE format(
            'CREATE TABLE IF NOT EXISTS %I PARTITION OF ledger_entries_partitioned FOR VALUES FROM (%L) TO (%L)',
            part_name,
            from_bound,
            to_bound
        );

        cur_month := next_month;
    END LOOP;
END $$;

-- Catch-all default partition so inserts outside pre-created ranges never fail.
CREATE TABLE ledger_entries_default
    PARTITION OF ledger_entries_partitioned DEFAULT;

-- Backfill existing ledger rows preserving identity IDs, then swap tables atomically.
INSERT INTO ledger_entries_partitioned (
    id,
    transaction_ref,
    ledger_account_id,
    loan_account_id,
    repayment_id,
    entry_type,
    amount,
    description,
    entry_timestamp,
    created_at
) OVERRIDING SYSTEM VALUE
SELECT
    id,
    transaction_ref,
    ledger_account_id,
    loan_account_id,
    repayment_id,
    entry_type,
    amount,
    description,
    entry_timestamp,
    created_at
FROM ledger_entries;

DROP TABLE ledger_entries;
ALTER TABLE ledger_entries_partitioned RENAME TO ledger_entries;

SELECT setval(
    pg_get_serial_sequence('ledger_entries', 'id'),
    COALESCE((SELECT MAX(id) FROM ledger_entries), 1),
    EXISTS (SELECT 1 FROM ledger_entries)
);

-- Local partitioned indexes propagated automatically to all child partitions.
CREATE INDEX idx_ledger_entries_account_ts
    ON ledger_entries (ledger_account_id, entry_timestamp DESC);
CREATE INDEX idx_ledger_entries_loan_account_ts
    ON ledger_entries (loan_account_id, entry_timestamp);
CREATE INDEX idx_ledger_entries_tx_ref
    ON ledger_entries (transaction_ref, entry_timestamp);
CREATE INDEX idx_ledger_entries_repayment_id
    ON ledger_entries (repayment_id);
