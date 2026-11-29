Project: Rinkosh, a digital lending platform.
Stack (strict): Angular + Angular Material, Spring Boot 3 (Java 17), Spring
Security + JWT, Spring Data JPA, PostgreSQL, Flyway. Docker for delivery only.
No Redis, Kafka, RabbitMQ or microservices.
Architecture: modular monolith, stateless backend. Packages: auth, customer,
origination, loanaccount, ledger, monitoring, integration, audit, common.
Rules: BigDecimal for money. DTOs + validation. Global exception handler.
No secrets in Git. Fake data only. Be concise: show a 5-line plan, then wait
for my "go". After finishing, list changed files and how to test. Do not
re-explain things I didn't ask about.