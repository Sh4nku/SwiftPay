# SwiftPay — Real-Time Payment Ledger

[![CI/CD](https://github.com/Sh4nku/SwiftPay/actions/workflows/ci-cd.yml/badge.svg)](https://github.com/Sh4nku/SwiftPay/actions)
[![Java](https://img.shields.io/badge/Java-21-orange)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3.5-green)](https://spring.io/projects/spring-boot)
[![Kafka](https://img.shields.io/badge/Kafka-KRaft-black)](https://kafka.apache.org/)
[![Redis](https://img.shields.io/badge/Redis-7-red)](https://redis.io/)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-15-blue)](https://www.postgresql.org/)

A production-grade, event-driven fintech platform for **P2P real-time money transfers** built for the SwiftPay Hackathon. Handles data consistency via ACID transactions, high-volume idempotency via Redis, and real-time audit logs via Kafka.

---

## Architecture

```
┌──────────────────────────────────────────────────────────────────┐
│  Client                                                          │
│    │  POST /v1/payments                                          │
│    ▼                                                             │
│  ┌─────────────────────────────────────────────────────────┐     │
│  │         Service A: Transaction Gateway (Port 8080)      │     │
│  │                                                         │     │
│  │  1. Idempotency check  ──────────► Redis (24h TTL)      │     │
│  │  2. Balance validation ──────────► Redis cache / PG     │     │
│  │  3. Save PENDING       ──────────► PostgreSQL           │     │
│  │  4. Publish event      ──────────► Kafka (payment.initiated)  │
│  └──────────────────────────┬──────────────────────────────┘     │
│                             │ Kafka event                        │
│                             ▼                                    │
│  ┌─────────────────────────────────────────────────────────┐     │
│  │         Service B: Ledger Service     (Port 8081)       │     │
│  │                                                         │     │
│  │  1. Consume PaymentInitiated                            │     │
│  │  2. Atomic Debit/Credit ─────────► PostgreSQL (ACID)   │     │
│  │  3. Write LedgerEntries ─────────► PostgreSQL           │     │
│  │  4. Publish result ──────────────► Kafka (payment.status)     │
│  │  5. GET /v1/ledger/transactions/{userId}                │     │
│  └─────────────────────────────────────────────────────────┘     │
│                             │ Kafka event                        │
│                             ▼                                    │
│  ┌─────────────────────────────────────────────────────────┐     │
│  │  Service A consumer: updates Payment status in PG       │     │
│  └─────────────────────────────────────────────────────────┘     │
└──────────────────────────────────────────────────────────────────┘
```

---

## Tech Stack

| Layer        | Technology                     |
|--------------|-------------------------------|
| Language     | Java 21 (Virtual Threads ready)|
| Framework    | Spring Boot 3.3.5             |
| Database     | PostgreSQL 15 (ACID, Flyway)  |
| Messaging    | Apache Kafka 7.6 (KRaft)      |
| Cache        | Redis 7 (Idempotency + Balance)|
| API Docs     | Swagger / OpenAPI 3           |
| Resilience   | RetryableTopic + DLT          |
| Testing      | JUnit 5, Mockito, Testcontainers|
| DevOps       | Docker, Docker Compose        |
| CI/CD        | GitHub Actions                |

---

## Project Structure

```
swiftpay/
├── transaction-gateway/          # Service A — REST API Gateway
│   └── src/main/java/com/swiftpay/gateway/
│       ├── controller/           # PaymentController, HealthController
│       ├── service/              # PaymentService, IdempotencyService
│       ├── repository/           # PaymentRepository, AccountRepository
│       ├── entity/               # Payment, Account, PaymentStatus
│       ├── dto/                  # PaymentDtos (Request/Response/Error)
│       ├── kafka/                # PaymentProducer, PaymentStatusConsumer, PaymentEvents
│       ├── config/               # KafkaConfig, RedisConfig, OpenApiConfig
│       └── exception/            # Global handler + domain exceptions
│
├── ledger-service/               # Service B — Kafka Consumer & Processor
│   └── src/main/java/com/swiftpay/ledger/
│       ├── controller/           # LedgerController, HealthController
│       ├── service/              # LedgerProcessor, TransactionHistoryService
│       ├── repository/           # LedgerEntryRepository, AccountRepository
│       ├── entity/               # LedgerEntry, Account, EntryType, Status
│       ├── dto/                  # LedgerDtos
│       ├── kafka/                # PaymentInitiatedConsumer, PaymentStatusProducer
│       ├── config/               # KafkaConfig, OpenApiConfig
│       └── exception/            # Global handler + domain exceptions
│
├── docker-compose.yml            # Full ecosystem (Postgres, Redis, Kafka, Services)
├── .github/workflows/ci-cd.yml   # CI: compile → test → Docker build → smoke test
└── pom.xml                       # Maven multi-module parent
```

---

## Quick Start

### Prerequisites
- Java 21
- Maven 3.9+
- Docker + Docker Compose

### Option 1 — Full Docker stack (recommended)

```bash
# Start everything (PostgreSQL + Redis + Kafka + both services)
docker compose up -d

# With Kafka UI dashboard (http://localhost:9000)
docker compose --profile tools up -d
```

### Option 2 — Infrastructure only, services local

```bash
# Start infrastructure
docker compose up -d postgres redis kafka

# Run Transaction Gateway
cd transaction-gateway && mvn spring-boot:run

# Run Ledger Service (in another terminal)
cd ledger-service && mvn spring-boot:run
```

### Run Tests

```bash
# Unit tests only (no Docker needed)
mvn test

# All tests including integration tests (Testcontainers spins up containers)
mvn verify
```

---

## API Reference

### Transaction Gateway — Port 8080

Swagger UI: http://localhost:8080/swagger-ui.html

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/v1/payments` | Initiate a P2P payment |
| `GET`  | `/v1/payments/{id}` | Get payment by UUID |
| `GET`  | `/v1/payments/by-transaction/{transactionId}` | Get payment by transaction ID |
| `GET`  | `/health` | Service health + dependency status |

#### POST /v1/payments

```json
{
  "transactionId": "unique-txn-001",
  "senderId": "user-001",
  "receiverId": "user-002",
  "amount": "250.00",
  "currency": "USD"
}
```

**Responses:**
- `201 Created` — Payment initiated (PENDING)
- `400 Bad Request` — Validation error
- `404 Not Found` — Sender or receiver not found
- `409 Conflict` — Duplicate `transactionId`
- `422 Unprocessable Entity` — Insufficient funds

### Ledger Service — Port 8081

Swagger UI: http://localhost:8081/swagger-ui.html

| Method | Endpoint | Description |
|--------|----------|-------------|
| `GET`  | `/v1/ledger/transactions/{userId}?page=0&size=20` | Paginated transaction history |
| `GET`  | `/health` | Service health |

---

## Key Design Decisions

### Idempotency via Redis
Every `transactionId` is stored in Redis with a 24-hour TTL after the first processing. Duplicate requests within the window return the existing record without re-processing — critical for preventing double charges on network retries.

### Atomic Debit/Credit
The Ledger Service uses `REPEATABLE_READ` isolation and pessimistic row-level locking (`SELECT ... FOR UPDATE`) on both account rows. Both balance updates and both ledger entries are committed in a single database transaction — either all succeed or all roll back.

### Event-Driven Decoupling
Service A publishes `PaymentInitiated` to Kafka and returns `PENDING` immediately — no synchronous coupling to the Ledger. Service B processes asynchronously and publishes `PaymentCompleted`/`PaymentFailed` back. Service A's consumer then updates the payment record.

### Resilience
Kafka consumers use `@RetryableTopic` with exponential back-off (3 attempts). Unrecoverable messages land on a `-dlt` dead-letter topic for manual replay or alerting.

### Observability
- Structured console logging with service name and trace context
- `/health` endpoint checks DB and Redis liveness
- Spring Actuator exposes `/actuator/health`, `/actuator/metrics`, `/actuator/prometheus`

---

## Sample cURL Calls

```bash
# Initiate a payment
curl -X POST http://localhost:8080/v1/payments \
  -H "Content-Type: application/json" \
  -d '{
    "transactionId": "txn-abc-123",
    "senderId": "user-001",
    "receiverId": "user-002",
    "amount": "100.00",
    "currency": "USD"
  }'

# Check payment status
curl http://localhost:8080/v1/payments/by-transaction/txn-abc-123

# Get user transaction history
curl "http://localhost:8081/v1/ledger/transactions/user-001?page=0&size=10"

# Health checks
curl http://localhost:8080/health
curl http://localhost:8081/health
```

---

## Error Handling

| Scenario | Behaviour |
|----------|-----------|
| Duplicate `transactionId` | Redis check → 409 Conflict, no DB write |
| Insufficient funds (Gateway) | Balance check → 422, no Kafka event |
| Insufficient funds (Ledger) | Business exception → FAILED event → FAILED ledger entry |
| Kafka consumer failure | Retry 3× with back-off → DLT on exhaustion |
| DB transient failure | Spring `@Transactional` rollback + Kafka retry |
| DB constraint violation | Caught, logged, FAILED status published |

---

## Seed Data

The following test accounts are seeded automatically via Flyway:

| User ID  | Balance     | Currency |
|----------|-------------|----------|
| user-001 | 100,000.00  | USD      |
| user-002 |  50,000.00  | USD      |
| user-003 |  75,000.00  | USD      |

---

## Related Project

- [payment-processing-service](https://github.com/Sh4nku/payment-processing-service) — original monolithic payment service this was evolved from
