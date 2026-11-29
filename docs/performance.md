# Performance Benchmarks (100,000 Loan Accounts & 1,000,000 EMI Rows)

All measurements below were captured on local **PostgreSQL 16.16** after seeding **100,000 `loan_accounts`** and **1,000,000 `emi_schedule` rows** (`70%` `STANDARD`/`ACTIVE`, `15%` `SMA_0`, `5%` `SMA_1`, `5%` `SMA_2`, `5%` `NPA`) via the dev-only JDBC batch seed runner (`PerformanceSeedRunner`).

---

## 1. Seeding Command (`dev` profile only)

```powershell
Set-Location backend
$env:DB_URL="jdbc:postgresql://localhost:5432/truedue"
$env:DB_USERNAME="truedue_app"
$env:DB_PASSWORD="change_me_local_only"
$env:JWT_SECRET="perf-seed-local-secret-must-exceed-32-bytes"
$env:SPRING_PROFILES_ACTIVE="dev"
mvn spring-boot:run "-Dspring-boot.run.arguments=--spring.main.web-application-type=none --truedue.dev.perf-seed.enabled=true --truedue.dev.perf-seed.close-after-seed=true --truedue.monitoring.scheduling.enabled=false"
```

Observed JDBC batch insert run (`2,000`-row chunks):
- Seeded `100,000` `loan_accounts` and `1,000,000` `emi_schedule` rows in **`94,968 ms`** (`~95s`).

---

## 2. Before vs. After Index Comparison (`V11__performance_indexes.sql`)

| Query | Plan Before (`V10`) | Time Before | Buffers Before | Plan After (`V11` + `VACUUM ANALYZE`) | Time After | Buffers After |
|---|---|---:|---:|---|---:|---:|
| **1a. Customer Loan List** (`WHERE customer_id = 10 ORDER BY created_at DESC, id DESC LIMIT 20`) | `Bitmap Heap Scan` + `top-N heapsort` | `1.379 ms` | `105` (`44 hit + 61 read`) | `Index Scan` on `idx_loan_accounts_customer_created_id` (no Sort) | **`0.574 ms`** | **`26`** (`4x` fewer) |
| **1b. Staff Status Loan List** (`WHERE status = 'DELINQUENT' ORDER BY created_at DESC, id DESC LIMIT 20`) | `Bitmap Heap Scan` (30,000 rows) + `top-N heapsort` | `28.362 ms` | `2,254` (`2,229 hit + 25 read`) | `Index Scan` on `idx_loan_accounts_status_created_id` (no Sort) | **`0.219 ms`** | **`5`** (`450x` fewer, `~130x` faster) |
| **2. Overdue Nightly Job** (1,000-row keyset chunk + `MIN(due_date)` where `status <> 'PAID'`) | 1,000 loops of `Index Scan` filtering `PAID` rows | `5.713 ms` | `4,095` (`4,070 hit + 25 read`) | `InitPlan` `LIMIT 1` **`Index Only Scan`** on `idx_emi_schedule_unpaid_account_due` (`Heap Fetches: 0`) | **`4.202 ms`** | **`3,029`** (0 heap fetches) |
| **3. Monitoring Summary** (`SUMMARY_SQL`: CTE over unpaid overdue EMIs + 100k account join) | `Bitmap Heap Scan` touching `13,334` blocks (`70,000` PAID rows filtered) | `221.156 ms` | `15,679` (`9,276 hit + 6,403 read`, `temp 122/283`) | **`Index Only Scan`** on `idx_emi_schedule_unpaid_due_include` (`Heap Fetches: 0`; EMI scan `76.89 ms -> 11.36 ms`, `13,456 -> 791` buffers) | **`113.899 ms`** (serial) / `143.373 ms` (parallel) | **`2,618`–`3,017`** (`34x` fewer EMI buffers) |

---

## 3. Captured `EXPLAIN (ANALYZE, BUFFERS)` Highlights

### Query 1b — Staff Loan List (`status = 'DELINQUENT'`, `LIMIT 20`)
- **Before:** `Bitmap Heap Scan on loan_accounts (rows=30000) -> Sort (top-N heapsort)`, `Buffers: shared hit=2229 read=25`, `Execution Time: 28.362 ms`.
- **After:** `Index Scan using idx_loan_accounts_status_created_id on loan_accounts (actual time=0.202..0.210 rows=20)`, `Buffers: shared hit=5`, `Execution Time: 0.219 ms`.

### Query 2 — Overdue Nightly Chunk Query (`1,000` accounts)
- **Before:** `SubPlan -> Aggregate -> Index Scan using idx_emi_schedule_loan_account_id (Filter: status <> 'PAID', Rows Removed by Filter: 1, loops=1000)`, `Buffers: shared hit=4070 read=25`, `Execution Time: 5.713 ms`.
- **After:** `SubPlan 2 -> Result -> InitPlan 1 -> Limit -> Index Only Scan using idx_emi_schedule_unpaid_account_due (Heap Fetches: 0, loops=1000)`, `Buffers: shared hit=3029`, `Execution Time: 4.202 ms`.

### Query 3 — Monitoring Summary (`SUMMARY_SQL`)
- **Before:** `Bitmap Index Scan on idx_emi_schedule_due_date -> Bitmap Heap Scan (actual time=12.575..76.889 rows=64999, Rows Removed by Filter: 70000, Heap Blocks: exact=13334)`, `Buffers: shared hit=9276 read=6403`, `Execution Time: 221.156 ms`.
- **After:** `Index Only Scan using idx_emi_schedule_unpaid_due_include (Index Cond: due_date < CURRENT_DATE, Heap Fetches: 0, actual time=0.491..10.629 rows=64999)`, `Buffers: shared hit=2224 read=394`, `Execution Time: 113.899 ms` (serial).

---

## 4. N+1 Audit on List Endpoints

- **`GET /api/loan-applications`** (`LoanApplicationService.list`): Uses `@EntityGraph(attributePaths = "product")` on `LoanApplicationRepository.findAll(Specification, Pageable)` so `loan_products` is fetched via SQL `JOIN` (`<= 2` statements total for a 20-item page: `SELECT` + `COUNT`, verified by `ListEndpointQueryCountTest`).
- **`GET /api/loan-accounts`** (`LoanAccountService.listAccounts`): Returns paginated `PagedResponse<LoanAccountResponse>` backed by scalar `LoanAccount` columns with `hibernate.default_batch_fetch_size: 20` configured globally (`<= 2` SQL statements for a 20-item page, verified by `ListEndpointQueryCountTest`).
- **`GET /api/monitoring/risky-accounts`** (`MonitoringQueryService.getRiskyAccounts`): Uses a single `JdbcTemplate` SQL CTE with `ROW_NUMBER() OVER (...)` and `COUNT(*) OVER ()` window functions (zero JPA entity loading).
