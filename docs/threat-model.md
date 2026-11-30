# TrueDue LMS Threat Model

This document identifies the core system assets, principal threats, and implemented controls across the TrueDue Digital Lending Platform.

## 1. Core Assets

| Asset | Sensitivity | Storage / Transport |
|---|---|---|
| **Authentication credentials & JWT keys** | Critical | `users.password_hash` (`BCrypt`), `refresh_tokens.token_hash` (`SHA-256`), HS256 `JWT_SECRET` (`>= 32` bytes), HTTPS/TLS in transit |
| **Customer PII & KYC data** | High | `customers` (`full_name`, `email`, `phone`, `national_id_masked`, `date_of_birth`, `monthly_income`), `loan_applications.kyc_result` / `credit_score` |
| **Loan accounts, balances & double-entry ledger** | Critical | `loan_accounts`, `emi_schedule`, `repayments`, `ledger_accounts`, `ledger_entries`, `idempotency_keys` |
| **Audit logs, monitoring & outbox events** | High | Append-only `audit_logs`, `loan_classification_history`, `outbox_events`, structured application logs |
| **Operational / Actuator endpoints** | Medium | `/actuator/health`, `/actuator/info`, `/actuator/metrics`, `/v3/api-docs` |

---

## 2. Threat Matrix & Implemented Controls

| Threat | Category (STRIDE / OWASP) | Attack Vector | Implemented Control |
|---|---|---|---|
| **Credential stuffing & brute-force login** | Spoofing / A07 | High-rate password guessing on `POST /api/auth/login` | Account lockout (`AuthService` locks account after failed attempts for `AUTH_LOCKOUT_DURATION`), BCrypt password hashing, and Bucket4j `RateLimitingFilter` returning HTTP `429` + `Retry-After`. |
| **Token replay / stolen refresh tokens** | Spoofing / A07 | Reusing rotated or logged-out refresh token | Single-use refresh-token rotation stored hashed (`SHA-256`) in `refresh_tokens`, explicit revocation on `/api/auth/logout`, short-lived HS256 access tokens. |
| **Broken object-level access control (IDOR)** | Elevation of Privilege / A01 | Customer reading or repaying another customer's loan/application | Method-level `@PreAuthorize` plus service-layer ownership verification (`CustomerService`, `LoanApplicationService`, `LoanAccountService`, `RepaymentService`) comparing `principal.userId()` / `customer.id()`. |
| **Maker-checker & workflow state bypass** | Tampering / A01, A04 | Creator/reviewer self-approving a loan, or disbursing an unapproved draft | `LoanStateMachine` transition & role matrix + independent maker-checker check forbidding `creator` or `reviewer` from calling `approve`/`reject`. |
| **Concurrent double-repayment / balance corruption** | Tampering / Race Condition | Parallel repayment requests or duplicate client retries | Required `Idempotency-Key` stored in `idempotency_keys` (`UNIQUE` key + SHA-256 payload hash returning `422` on conflict) + PostgreSQL pessimistic row lock (`SELECT ... FOR UPDATE`) in `@Transactional` boundary. |
| **SQL injection** | Tampering / A03 | Untrusted parameters injected into SQL statements or sort fields | Parameterized JPA/JPQL and `JdbcTemplate` bind variables (`?` / `:param`), no string-concatenated SQL, and strict `ALLOWED_SORT_FIELDS` whitelists + `<= 100` page-size caps. |
| **Unbalanced ledger writes / silent partial commits** | Repudiation / Tampering | Failure between loan balance update, ledger posting, outbox enqueue, or audit log | Single `@Transactional` ACID unit spanning business update + `DoubleEntryLedgerService` + `AuditService` (`Propagation.REQUIRED`) + `OutboxService` (`Propagation.REQUIRED`). |
| **PII & secret leakage in logs** | Information Disclosure / A09 | Raw emails, Bearer JWTs, refresh tokens, or national IDs logged or CRLF-injected | Structured JSON Logback formatting (`logback-spring.xml`) powered by `MaskingLogConverter` / `LogMasker`, sanitized `X-Correlation-Id` in `CorrelationIdFilter` (`[A-Za-z0-9._-]{1,64}`), and generic client errors via `GlobalExceptionHandler`. |
| **Cross-origin abuse & browser header attacks** | Information Disclosure / A05 | Arbitrary origin API calls, clickjacking, MIME sniffing | Explicit CORS allowlist (`truedue.cors.allowed-origins`), exposed `X-Correlation-Id` / `Retry-After` only, plus `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, strict `CSP`, `Referrer-Policy`, `Permissions-Policy`, and `HSTS`. |
| **Unauthorized operational & Swagger reconnaissance** | Information Disclosure / A01, A05 | Unauthenticated access to metrics, DB diagnostics, or API docs | Actuator endpoints other than `/actuator/health` restricted to `ROLE_ADMIN`; `/actuator/health` shows DB details (`DatabaseHealthIndicator`) only to authorized `ADMIN`s; Swagger/OpenAPI disabled in `application-prod.yml`. |
| **Overlapping batch jobs / multi-instance double publish** | Denial of Integrity / A04 | Two replicas running nightly overdue classification or outbox dispatch simultaneously | ShedLock JDBC distributed lock (`shedlock` table + `LockAssert`) on `OverdueClassificationJob`, and `SELECT ... FOR UPDATE SKIP LOCKED` on `OutboxPublisherService` with `5`-retry dead-letter transition (`FAILED`). |
