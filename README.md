# Rinkosh Digital Lending Platform

Modular monolith built with Spring Boot 3 (Java 17), PostgreSQL, Flyway, and Angular + Angular Material.

## Environment Variables

Copy `.env.example` to `.env` and set local values (never commit `.env`):

- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`
- `JWT_SECRET` (minimum 32 bytes for HS256)
- `JWT_ACCESS_EXPIRATION` (default `PT15M`)
- `JWT_REFRESH_EXPIRATION` (default `P7D`)
- `CORS_ALLOWED_ORIGINS` (default `http://localhost:4200`)
- `DEV_SEED_PASSWORD` (dev profile only, e.g. `RinkoshDemo!2026`)

## Dev Seed Accounts (`dev` profile)

When `SPRING_PROFILES_ACTIVE=dev` and `DEV_SEED_PASSWORD` is set, the following fake demo users are seeded using `DEV_SEED_PASSWORD`:

| Email | Role |
|---|---|
| `customer@rinkosh.test` | `CUSTOMER` |
| `officer@rinkosh.test` | `LOAN_OFFICER` |
| `approver@rinkosh.test` | `APPROVER` |
| `admin@rinkosh.test` | `ADMIN` |

## Running Tests

```bash
cd backend
mvn test
```
