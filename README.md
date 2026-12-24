# PriceMatrix — B2B Commercial Pricing & Quotation Engine

PriceMatrix is a Java 21 / Spring Boot 4 backend engine for B2B commercial pricing calculations, stacked rule evaluation with a configurable margin-protection cap, idempotent checkouts, and race-safe limited-quota coupon redemption on MySQL 8.

> Authoritative project rules live in [RULES.md](RULES.md) and phase status lives in [PROGRESS.md](PROGRESS.md).

---

## Tech Stack

| Component | Version / Artifact |
| :--- | :--- |
| Language | Java 21 |
| Framework | Spring Boot `4.2.1` (`spring-boot-starter-webmvc`, Spring Framework `7.1.1`) |
| Database & ORM | MySQL `8.0`, Spring Data JPA (Hibernate `7.4.18.Final`, `ddl-auto: validate`) |
| Migrations | Flyway `12.11.0` (`spring-boot-starter-flyway`, `flyway-mysql`) |
| JSON | Jackson 3 (`3.1.9`, `tools.jackson.*`) |
| OpenAPI / Swagger UI | `springdoc-openapi-starter-webmvc-ui` `3.3.1` |
| Observability | Spring Boot Actuator (`/actuator/health`), SLF4J |
| Testing | JUnit 6, Mockito, MockMvc, Testcontainers `2.0.5` (real MySQL 8.0, no H2) |
| Containers & CI | Docker Compose (multi-stage Dockerfile), GitHub Actions (`mvn clean verify`) |
| Load Testing | `k6` (`loadtest/calculate.js`) |

---

## Architecture Diagram

```mermaid
flowchart LR
    Client["Client / Simulator UI"] --> Ctrl["REST Controllers (/api/pricing, /api/coupons, /api/quotes)"]
    Ctrl --> CalcSvc["PricingService (read-only)"]
    Ctrl --> CheckoutFacade["CheckoutService (replay/conflict facade)"]
    CheckoutFacade --> CheckoutTx["CheckoutTransactionService (@Transactional)"]
    CalcSvc --> Engine["PricingEngineService (OCP rule chain)"]
    CheckoutTx --> Engine
    Engine --> Bulk["10. BulkDiscountRule"]
    Bulk --> Tier["20. CustomerTierRule"]
    Tier --> Coupon["30. CouponDiscountRule"]
    Coupon --> Cap["40. MaxDiscountCapRule (trims last first)"]
    CheckoutTx --> CouponRepo["CouponRepository (PESSIMISTIC_WRITE)"]
    CheckoutTx --> QuoteRepo["PriceQuoteRepository (UNIQUE order_reference)"]
    CheckoutTx --> RedempRepo["CouponRedemptionRepository"]
    CouponRepo --> MySQL[("MySQL 8.0 + Flyway")]
    QuoteRepo --> MySQL
    RedempRepo --> MySQL
```

---

## Quick Start

### Option 1: Docker Compose (Recommended)

Starts both **MySQL 8.0** and the **PriceMatrix Spring Boot app** (Flyway migrations run automatically on startup):

```bash
docker compose up --build
```

- Simulator & Concurrency Lab UI: `http://localhost:8080`
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- Health Check: `http://localhost:8080/actuator/health`

Stop containers:

```bash
docker compose down
```

### Option 2: Run Locally with Maven

1. Start MySQL 8 (e.g., `docker compose up -d mysql`).
2. Set environment variables (see `.env.example` — PowerShell example below):

```powershell
$env:DB_URL="jdbc:mysql://localhost:3306/pricematrix_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
$env:DB_USERNAME="pricematrix"
$env:DB_PASSWORD="pricematrix_dev"
mvn spring-boot:run
```

### Running Tests

```bash
# Unit, MockMvc, and contract tests
mvn test

# Full build + real MySQL 8.0 Testcontainers integration & concurrency tests (requires Docker)
mvn clean verify
```

---

## API Examples

### 1. Dry-run Calculation (never writes to DB)

```bash
curl -X POST http://localhost:8080/api/pricing/calculate \
  -H "Content-Type: application/json" \
  -d '{
    "quantity": 120,
    "unitPrice": 833.333333,
    "customerTier": "STANDARD",
    "couponCode": "SAVE2000"
  }'
```

Expected: `baseSubtotal: 100000.00`, bulk `10000.00` + coupon `2000.00` = `totalDiscount: 12000.00`, `finalPayableAmount: 88000.00`, `couponStatus: "APPLIED"`.

For `"customerTier": "VIP"` on the same order: bulk `10000.00` + tier `5000.00` already reaches the `15%` cap (`15000.00`), so `SAVE2000` is trimmed to `0.00`, `couponStatus: "NOT_CONSUMED_CAP"`, and `message` explains why.

### 2. Transactional Checkout (idempotent by `orderReference`)

```bash
curl -X POST http://localhost:8080/api/pricing/checkout \
  -H "Content-Type: application/json" \
  -d '{
    "orderReference": "ORD-2026-0001",
    "customerId": "CUST-42",
    "quantity": 120,
    "unitPrice": 833.333333,
    "customerTier": "STANDARD",
    "couponCode": "SAVE2000"
  }'
```

- Repeating the exact same `orderReference` + payload returns the original quote (`replayed: true`) and consumes nothing.
- Repeating the same `orderReference` with a different payload returns **`409 Conflict`** (`ProblemDetail`).

### 3. Manage Coupons & Query Quotes

```bash
# List coupons with live usage
curl http://localhost:8080/api/coupons

# Create a new limited-quota coupon
curl -X POST http://localhost:8080/api/coupons \
  -H "Content-Type: application/json" \
  -d '{
    "code": "WINTER500",
    "discountType": "FLAT",
    "discountValue": 500.00,
    "maxUses": 10
  }'

# List persisted quotes (paginated, newest first)
curl "http://localhost:8080/api/quotes?page=0&size=20"
```

### Error Format (RFC 9457 `ProblemDetail`)

| HTTP Status | Meaning |
| :--- | :--- |
| `400 Bad Request` | Validation failure, malformed JSON, invalid enum/range |
| `404 Not Found` | Unknown coupon code |
| `409 Conflict` | Coupon quota exhausted, duplicate coupon code, or `orderReference` payload conflict |
| `422 Unprocessable Content` | Expired or inactive coupon |

---

## Key Design Decisions

1. **Exact Financial Math:** All money uses `BigDecimal`, scale `2`, `RoundingMode.HALF_UP`, compared strictly with `compareTo`. Schema columns use `DECIMAL` in MySQL 8.
2. **Extensible Rule Pipeline (Strategy + Chain of Responsibility):** `PricingEngineService` executes all Spring `PricingRule` beans sorted by `order()` (`10` Bulk → `20` Tier → `30` Coupon → `40` Cap). Adding a new rule requires zero edits to the engine.
3. **Database-Driven Rules:** Thresholds, tier rates, and the max discount cap (`15.00%`) live in `pricing_rules` (seeded by Flyway V2), never hardcoded.
4. **Additive Base Percentages & Cap Trimming:** Bulk and tier percentages both calculate on `baseSubtotal`. When total discounts exceed the cap, `MaxDiscountCapRule` trims the **last applied discount first** (coupon → tier → bulk). If a coupon is trimmed to `0.00`, it is **not consumed** and the response explains why; if partly trimmed (`> 0.00`), it **is consumed** for the effective amount.
5. **Pessimistic Locking & First-Load Invariant:** Inside `CheckoutTransactionService.executeCheckout` (one `@Transactional` method), `CouponRepository.findByCodeForUpdate` (`SELECT ... FOR UPDATE`) is strictly the **first** load of the coupon row in the transaction.
6. **Idempotency Safety Net:** `price_quotes.order_reference` and `coupon_redemptions.order_reference` carry DB `UNIQUE` constraints. `CheckoutService` catches `DataIntegrityViolationException` *after* the inner transaction rolls back and resolves the committed winner in a fresh read-only transaction (replay or `409`, never `500`).

### Verified Concurrency Results (Phase 4 — Real MySQL 8.0 Testcontainers)

Measured with `CheckoutConcurrencyIT` (`@RepeatedTest(10)`, no H2, no `@Transactional` on test methods):

- **50 threads vs 5-use coupon (with `PESSIMISTIC_WRITE`):** `10/10` runs passed — exactly `5` succeeded, `45` got `CouponQuotaExhaustedException`, `current_uses = 5`, `5` redemption rows.
- **20 parallel calls, same `orderReference`:** `10/10` runs passed — `0` unexpected errors / `0` HTTP 500s, `1` unique `quoteId`, `current_uses = 1`, `1` redemption row.
- **Without lock (intentional failure test):** `10/10` runs failed — `7–10` redemptions persisted for a `5`-use coupon while `current_uses` only showed `4–5` (lost update + over-redemption), plus `40–43` InnoDB deadlocks.

---

## Load Testing (`k6`)

Run against a running PriceMatrix instance:

```bash
k6 run loadtest/calculate.js
# or override target host:
k6 run -e BASE_URL=http://localhost:8080 loadtest/calculate.js
```

### Benchmark Results *(replace placeholders after running `k6`)*

| Metric | Measured Value |
| :--- | :--- |
| Requests/sec | `[TBD — run k6]` |
| `p95` latency | `[TBD — run k6]` ms |
| Error rate | `[TBD — run k6]` % |
| Environment (CPU / RAM / OS) | `[TBD]` |

---

## Known Limitations

- **No authentication or authorization:** All endpoints (including `POST /api/coupons` and `POST /api/pricing/checkout`) are publicly accessible without login, API keys, or role checks.
- **Client-trusted `customerTier`:** The API currently trusts the `customerTier` (`STANDARD` / `VIP`) supplied in the request body instead of deriving it from an authenticated customer account in the database.
- **Not safe for public deployment as-is:** Do not expose this service directly to the public internet without adding authentication/authorization, server-side customer tier lookup, rate limiting, HTTPS/TLS termination, and proper secret management.
- **Single line item per request:** Quotes evaluate one `quantity × unitPrice` item per request.
- **No coupon update/delete endpoints yet:** Coupons can be created and listed, and pricing rules are managed via Flyway migrations / SQL.
