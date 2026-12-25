# PriceMatrix — B2B Commercial Pricing & Quotation Engine

A Java 21 / Spring Boot 4 backend service that evaluates stacked B2B commercial pricing rules with exact `BigDecimal` arithmetic, enforces a configurable 15% margin-protection cap, and guarantees zero promo-quota over-redemption under concurrent checkouts on MySQL 8.

[![CI](https://github.com/Ankit-KDs/PriceMatrix/actions/workflows/ci.yml/badge.svg)](https://github.com/Ankit-KDs/PriceMatrix/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-007396?style=flat-square&logo=openjdk&logoColor=white)
![Spring Boot 4.2.1](https://img.shields.io/badge/Spring%20Boot-4.2.1-6DB33F?style=flat-square&logo=springboot&logoColor=white)
![MySQL 8.0](https://img.shields.io/badge/MySQL-8.0-4479A1?style=flat-square&logo=mysql&logoColor=white)
![Flyway 12.11](https://img.shields.io/badge/Flyway-12.11.0-CC0200?style=flat-square&logo=flyway&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?style=flat-square&logo=docker&logoColor=white)
![k6](https://img.shields.io/badge/k6-Load%20Test-7D64FF?style=flat-square&logo=k6&logoColor=white)

---

## Live Demo

- **Live Console:** https://pricematrix-lx7v.onrender.com
- **Swagger API Docs:** https://pricematrix-lx7v.onrender.com/swagger-ui.html

> Note: Hosted on Render's free tier, so the first request after inactivity may take ~40–50 seconds while the container wakes up.

---

## Interactive Dashboard Preview

![PriceMatrix Enterprise Console](docs/images/dashboard.png)

Live console screenshot showing the **Quotation Calculator** with a committed `PARTLY_TRIMMED` waterfall (`BULK_100_PLUS` + `SAVE12` capped at `15%`, total discount `-1,512,000.00`) alongside a **5/50 Concurrency Test** (`200 OK: 5`, `409 Locked: 45`, `Errors: 0`, `DB Usage: 5/5`) and the translucent status execution matrix.

---

## Core Engineering Highlights

- **Stacked Rule Evaluation & Margin Protection:** Executes Spring-managed `PricingRule` beans in deterministic order (`BulkDiscountRule` → `CustomerTierRule` → `CouponDiscountRule` → `MaxDiscountCapRule`) using database-backed thresholds and percentages (`pricing_rules`). All monetary values use `BigDecimal` (scale `2`, `RoundingMode.HALF_UP`, `compareTo` comparisons) and `DECIMAL` columns. Bulk and tier rebates calculate additively on `baseSubtotal`, and the 15% cap trims the last applied discount first (leaving a coupon unconsumed when trimmed to `0.00`).
- **Concurrency-Safe Quota Locking:** Checkout executes in a single `@Transactional` method (`CheckoutTransactionService`) where `CouponRepository.findByCodeForUpdate` executes plain native SQL (`SELECT * FROM coupons WHERE code = :code FOR UPDATE`) as the first load of the coupon row. Parallel checkouts serialize cleanly on the target row and return `409 Conflict` once `current_uses == max_uses`. A `UNIQUE` constraint on `order_reference` combined with a non-transactional replay facade (`CheckoutService`) ensures duplicate submissions never oversell and return either the original quote or `409 Conflict`.
- **Schema & Contract Reliability:** MySQL 8 schema and seed data (`BULK_100_PLUS`, `TIER_VIP`, `MAX_CAP_15`, `SAVE2000`) are managed exclusively by Flyway (`V1__init_schema.sql`, `V2__seed_initial_data.sql`) with `spring.jpa.hibernate.ddl-auto: validate` and `spring.jpa.open-in-view: false`. Request payloads use validated Java records, errors return RFC 9457 `ProblemDetail`, and interactive API documentation is exposed via `springdoc-openapi` `3.3.1`.

---

## System Architecture & Pricing Flow

```mermaid
flowchart LR
    Client["Client / Enterprise Console"] --> Ctrl["REST Controllers (/api/pricing, /api/coupons, /api/quotes)"]
    Ctrl --> Calc["PricingService (read-only dry-run)"]
    Ctrl --> Checkout["CheckoutService (replay/conflict facade)"]
    Checkout --> CheckoutTx["CheckoutTransactionService (@Transactional + PESSIMISTIC_WRITE)"]
    Calc --> Engine["PricingEngineService (Bulk -> Tier -> Coupon -> 15% Cap)"]
    CheckoutTx --> Engine
    Engine --> Pool["HikariCP Pool (max: 30, min-idle: 10)"]
    CheckoutTx --> Pool
    Pool --> DB[("MySQL 8.0 (Flyway Managed)")]
```

---

## Performance Benchmark & Tuning (`k6` Load Test)

Tested locally against `POST /api/pricing/calculate` using `loadtest/calculate.js` (`10s → 10 VUs`, `20s → 30 VUs`, `30s → 30 VUs`, `10s → 0 VUs`, total duration `1m 10s`, threshold `p(95) < 200 ms`, error rate `< 1%`):

| Configuration | `p95` Latency | Throughput | Total Requests | Error Rate | Threshold |
| :--- | :---: | :---: | :---: | :---: | :---: |
| **Before** (Default HikariCP pool `10` + `INFO` logging) | `432.68 ms` | `79.77 req/s` | `5,585` | `0.00%` | Crossed |
| **After** (Tuned HikariCP `maximum-pool-size: 30`, `minimum-idle: 10` + `WARN` logging) | **`74.56 ms`** (`-82.8%`) | **`162.37 req/s`** (`+103.5%`) | **`11,379`** | `0.00%` | **Passed** |

![k6 Load Test Benchmark](docs/images/k6-benchmark.png)

> Tuned settings are configured directly in [`src/main/resources/application.yml`](src/main/resources/application.yml) (`spring.datasource.hikari.maximum-pool-size: 30`, `minimum-idle: 10`, `logging.level.com.pricematrix: WARN`).

---

## API Reference

| Method | Endpoint | Purpose | Key Status Codes |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/pricing/calculate` | Dry-run quotation calculation (read-only, never writes to DB) | `200`, `400`, `404`, `409`, `422` |
| `POST` | `/api/pricing/checkout` | Atomic order checkout with unique `orderReference` idempotency and coupon row lock | `200`, `400`, `404`, `409`, `422` |
| `GET` | `/api/coupons` | List all coupons with live `currentUses` / `maxUses` status | `200` |
| `POST` | `/api/coupons` | Create a new limited-quota coupon (`FLAT` or `PERCENTAGE`) | `201`, `400`, `409` |
| `GET` | `/api/quotes` | List persisted quotes (paginated, newest first: `page`, `size`) | `200`, `400` |
| `GET` | `/swagger-ui.html` | Interactive OpenAPI / Swagger UI documentation | `200` |
| `GET` | `/actuator/health` | Application liveness and readiness health check | `200` |

Errors follow RFC 9457 **`ProblemDetail`**: `400` validation / bad input, `404` unknown coupon, `409` exhausted quota / duplicate coupon / conflicting `orderReference`, `422` expired or inactive coupon.

---

## Quickstart

### Option A: Docker Compose

Builds the multi-stage Docker image (JDK 21 build → JRE 21 non-root runtime) and starts MySQL 8.0 and the application with healthchecks:

```bash
docker compose up --build
```

### Option B: Local Maven Run

1. Start MySQL 8.0 (e.g., `docker compose up -d mysql`).
2. Set the environment variables defined in [`.env.example`](.env.example):

```bash
# Required
DB_URL=jdbc:mysql://localhost:3306/pricematrix_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC
DB_USERNAME=pricematrix
DB_PASSWORD=pricematrix_dev

# Optional (defaults to 8080)
SERVER_PORT=8080
```

PowerShell example:

```powershell
$env:DB_URL="jdbc:mysql://localhost:3306/pricematrix_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
$env:DB_USERNAME="pricematrix"
$env:DB_PASSWORD="pricematrix_dev"
mvn spring-boot:run
```

### Cloud Deployment

The containerized Spring Boot application runs on **Render (Docker)** connected to **TiDB Cloud Serverless** (MySQL-compatible):

- **Port & Pool Configuration:** Controlled via environment variables in [`src/main/resources/application.yml`](src/main/resources/application.yml) — `PORT` (falls back to `SERVER_PORT`, default `8080`), `HIKARI_MAX_POOL` (default `30`), and `HIKARI_MIN_IDLE` (default `10`).
- **TiDB Compatibility:** `CouponRepository.findByCodeForUpdate` uses a plain native SQL `SELECT * FROM coupons WHERE code = :code FOR UPDATE` query rather than JPA `@Lock(PESSIMISTIC_WRITE)`, avoiding Hibernate's `FOR UPDATE OF <alias>` syntax which TiDB does not support.

### Service URLs

- **Enterprise Console:** `http://localhost:8080`
- **Swagger UI:** `http://localhost:8080/swagger-ui.html`
- **OpenAPI Spec:** `http://localhost:8080/v3/api-docs`
- **Health Check:** `http://localhost:8080/actuator/health`

---

## Testing & Verification

```bash
# Unit, MockMvc, and static UI contract tests
mvn test

# Full build + MySQL 8.0 Testcontainers integration & concurrency tests (requires Docker)
mvn verify

# k6 load test against a running instance
k6 run loadtest/calculate.js
# Custom target host:
k6 run -e BASE_URL=http://localhost:8080 loadtest/calculate.js
```

**Test Suite Coverage:**

- `PricingEngineServiceTest` — bulk threshold boundaries, additive tier rebates, `BigDecimal` `HALF_UP` rounding, cap trimming (full & partial coupon consumption), expired/inactive coupons, flat coupons exceeding order total, and Open/Closed rule extensibility.
- `PricingServiceTest` — dry-run read-only behavior, `CouponStatus` mapping, and coupon availability exceptions.
- `PricingApiMockMvcTest` — validation constraints, `POST /api/pricing/calculate`, `POST /api/pricing/checkout`, coupon CRUD, quote pagination, and `ProblemDetail` responses (`400`/`404`/`409`/`422`).
- `StaticUiContractTest` — static console endpoint wiring, dynamic Blast Lab controls, ledger scroll/sorting markers, and strict DOM safety (no `innerHTML`/`outerHTML`/`document.write`).
- `FlywayMigrationIT` — real MySQL 8.0 Testcontainers verification of Flyway V1/V2 migrations, seed rows, unique constraints, `/actuator/health`, and `/v3/api-docs`.
- `CheckoutConcurrencyIT` — real MySQL 8.0 Testcontainers multithreaded stress tests (`@RepeatedTest(10)`): 50 parallel threads competing for a 5-use coupon (strictly `5` succeeded / `45` rejected) and 20 parallel calls sharing one `orderReference` (coupon consumed once, zero `500`s), plus rollback and no-coupon checkout checks.
