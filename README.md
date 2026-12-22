
# OneSeat

**A seat is sold exactly once, even when thousands of users compete for it.**

OneSeat is a backend-focused event seat-booking platform designed to handle concurrent reservations safely, prevent overselling, and avoid duplicate payment operations.

The project focuses on backend engineering concepts such as concurrency control, database constraints, idempotency, distributed service communication, failure recovery, and performance testing.

**Project status**

- Architecture and design completed through Day 7.
- Day 8 completed: Booking Service project foundation established.
- Day 9 completed and verified: PostgreSQL schema, JPA entities, repositories and persistence integration tests.
- Day 10 completed and locally verified: event APIs, validation, exception handling, OpenAPI documentation, correlation-ID handling and request-scoped logging.
- Day 11 completed and locally verified: Redis seat holds, hold API and HTTP 409 handling.
- Day 12 completed and locally verified: owner-checked Redis hold release, release API, automated tests and Booking Service CI.
- Day 13 completed and locally verified: transactional booking confirmation, post-commit Redis cleanup, idempotency, database-enforced seat claims, conflict handling and concurrency tests.
- Day 14 completed and locally verified: four-seat hold hardening, concurrent reservation protection, owner-checked booking retrieval and Week 2 retrospective. Booking Service GitHub Actions CI passed (run #13). The annotated `v0.1` release tag remains a separate release follow-up.
---

## Problem Statement

Popular events can sell out within seconds. Under heavy concurrent traffic, poorly designed booking systems can:

- Sell the same seat to multiple users.
- Lose reservations when temporary holds expire.
- Charge customers more than once when requests are retried.
- Lose notification events when a service or message broker fails.
- Leave bookings in an uncertain state after payment timeouts.

OneSeat is designed to address these problems through temporary seat holds, durable database constraints, idempotent operations, and reliable event publishing.

## Project Goals

- Prevent oversold seats under concurrent requests.
- Prevent duplicate payment operations when requests are retried.
- Support temporary seat reservations with automatic expiration.
- Maintain durable seat ownership in PostgreSQL.
- Handle payment timeouts and uncertain outcomes safely.
- Publish booking confirmation events reliably.
- Measure latency, throughput, and correctness under load.
- Demonstrate deployment using Docker and Kubernetes.

## Technology Stack

The following technologies form the planned implementation stack.

| Category | Technology |
|---|---|
| Language | Java 21 |
| Backend | Spring Boot 4.2.1 |
| Build | Maven |
| Database | PostgreSQL |
| Caching and temporary holds | Redis |
| Messaging | Apache Kafka |
| Database migrations | Flyway |
| Testing | JUnit 5, Mockito, Testcontainers |
| API documentation | OpenAPI |
| Load testing | k6 |
| Containerization | Docker |
| Orchestration | Kubernetes |
| CI/CD | GitHub Actions |

---

## Architecture Overview

OneSeat is designed as three independent Spring Boot services.

Each service owns its data and communicates with other services only through REST or Kafka.

| Service | Port | Database | Responsibility |
|---|---:|---|---|
| booking-service | 8081 | booking_db | Events, seats, temporary holds, bookings and transactional outbox |
| payment-service | 8082 | payment_db | Payment operations and payment idempotency |
| notification-service | 8083 | notification_db | Kafka event consumption and processed-event tracking |

Each service will have its own Maven project, dependencies, database migrations, Dockerfile and CI workflow.

There will be no shared application library, shared service entities, or direct access to another service's database.

A single PostgreSQL container will host the three separate databases during local development.

### Service Communication

- Client requests are handled by booking-service.
- booking-service communicates synchronously with payment-service using REST.
- A circuit breaker protects the booking workflow from repeated calls to an unhealthy payment-service.
- booking-service publishes booking confirmation events through Kafka using the transactional outbox pattern.
- notification-service consumes booking confirmation events from Kafka.
- Inter-service REST requests carry an `X-Correlation-Id` header.

### Architecture Diagram

```mermaid
flowchart LR
    Client["Client / Swagger UI"]

    subgraph Booking["booking-service :8081"]
        BookingAPI["Events, Seats, Holds, Bookings"]
        Outbox["Outbox Publisher"]
    end

    subgraph Payment["payment-service :8082"]
        PaymentAPI["Payment API"]
    end

    subgraph Notification["notification-service :8083"]
        Consumer["Kafka Consumer"]
    end

    BookingDB[("booking_db")]
    PaymentDB[("payment_db")]
    NotificationDB[("notification_db")]

    Redis[("Redis: temporary seat holds")]
    Kafka[["Kafka"]]

    Client --> BookingAPI
    BookingAPI --> Redis
    BookingAPI --> BookingDB
    BookingAPI -->|"REST + Circuit Breaker"| PaymentAPI
    PaymentAPI --> PaymentDB
    BookingDB --> Outbox
    Outbox --> Kafka
    Kafka --> Consumer
    Consumer --> NotificationDB
```

---

## Core Design Decisions

### 1. Seat Reservation and Concurrency Control

Redis is used for temporary seat holds, while PostgreSQL remains the source of truth for durable seat ownership.

- A user can hold a maximum of four seats per request.
- Each temporary hold lasts five minutes.
- Seat holds are all-or-nothing: if any requested seat is unavailable, none of the seats are held.
- Redis operations must prevent two users from acquiring the same temporary hold.
- PostgreSQL uses an active booking-seat constraint to prevent the same seat from being claimed by multiple bookings.

The `booking_seats` table uses a partial unique index on `(event_id, seat_id)` where `released_at IS NULL`.

`PENDING` and `CONFIRMED` bookings retain their active database seat claims. `FAILED` and `EXPIRED` bookings release their claims transactionally.

Redis expiration alone must never make a seat available if an active database booking-seat claim still exists.

### 2. Booking Confirmation and Idempotency

Booking confirmation requires an `Idempotency-Key`.

- Booking confirmation idempotency is scoped by `(user_id, endpoint, idempotency_key)`.
- Repeating a request with the same user, endpoint, idempotency key and request body returns the original stored HTTP response.
- Reusing the same idempotency scope with a different request body returns HTTP 409 Conflict.
- Idempotency records are persisted in booking-service's database.
- An idempotent replay returns the original response, even if the booking state has subsequently changed.
- Clients must use `GET /bookings/{bookingId}` to retrieve the latest booking status.
- Retrying a confirmation request must never initiate a duplicate payment operation.

Payment-service uses `bookingId` as its payment idempotency key. Repeated requests for the same booking must return the stored payment operation rather than initiate another charge.

### 3. Payment Failure and Uncertain Outcomes

OneSeat uses a simulated payment provider. No real money is moved.

Payment-service persists a `PROCESSING` operation before executing the simulated payment.

Payment states:

| Status | Meaning |
|---|---|
| `PROCESSING` | Payment operation is in progress |
| `TIMED_OUT` | Payment outcome is unresolved |
| `SUCCEEDED` | Payment definitively succeeded |
| `FAILED` | Payment definitively failed |

`PROCESSING` and `TIMED_OUT` are unresolved states, not proof of payment failure.

When the payment outcome is uncertain:

- The booking remains `PENDING`.
- Its active database seat claims remain protected.
- Booking-service reconciles the payment using `GET /charges/{bookingId}`.
- If the payment service returns `404`, booking-service safely retries `POST /charges` using the same booking ID and idempotency key.
- A booking moves out of `PENDING` only after a definitive `SUCCEEDED` or `FAILED` result.

A payment timeout must never automatically release the seats or cause a second payment operation.

### 4. Transactional Outbox

Booking confirmation and outbox event creation happen in the same booking database transaction.

This prevents a confirmed booking from being committed without its corresponding event being recorded for publication.

The outbox publisher sends pending events to Kafka. If Kafka is unavailable, unpublished events remain in the database and can be published after recovery.

### 5. Kafka Consumer Reliability

The notification-service consumes the `booking.confirmed` event.

- Kafka message key: `bookingId`.
- Consumer idempotency is maintained using the `processed_events` table.
- The consumer uses bounded retries with delays of 1, 2 and 4 seconds.
- After the maximum retry attempts, the event is sent to `booking.confirmed.dlq`.
- The original Kafka offset is committed only after successful processing or successful DLQ publication.
- The original event ID is preserved during DLQ replay.

The initial retry design accepts partition blocking while a message is being retried.

---

## Booking Lifecycle

### Booking Statuses

| Status | Meaning |
|---|---|
| `PENDING` | Booking created; payment outcome not yet definitive |
| `CONFIRMED` | Payment succeeded and booking confirmed |
| `FAILED` | Payment definitively failed |
| `EXPIRED` | Booking expired according to the defined booking rules |

### High-Level Confirmation Flow

1. The client requests a temporary hold for one to four seats.
2. booking-service validates availability and creates the temporary Redis hold.
3. The client submits a booking confirmation request with the hold token and `Idempotency-Key`.
4. booking-service validates hold ownership and remaining hold time.
5. booking-service creates the `PENDING` booking and durable seat claims.
6. booking-service calls payment-service through REST.
7. Payment-service processes the simulated payment idempotently.
8. A definitive successful payment result moves the booking to `CONFIRMED`.
9. A definitive failed payment result moves the booking to `FAILED` and releases its seat claims.
10. An uncertain payment result leaves the booking `PENDING` until reconciliation establishes the final outcome.
11. Booking confirmation and the outbox event are committed together.
12. The outbox publisher sends `booking.confirmed` to Kafka.
13. notification-service consumes and processes the event idempotently.

---

## Non-Functional Requirements

These are provisional engineering targets to be measured during implementation and performance testing. They are not achieved or verified results.

| Area | Target |
|---|---|
| Seat correctness | Zero oversold seats in concurrency and load tests |
| Payment correctness | Zero duplicate charges |
| Hold latency | p95 under 300 ms |
| Confirm latency | p95 under 500 ms for healthy simulated payment processing |
| Availability latency | p95 under 150 ms |
| Throughput | 1,000 or more requests per second sustained for 60 seconds |
| Idempotency | 100% of retries using the same user, endpoint and Idempotency-Key with an identical request body return the original stored response; 0 duplicate charges |
| Recovery | Stalled work resumes within 30 seconds of dependency recovery |
| Seat availability | Seats without active database booking claims become available within 1 second after temporary hold expiry |

Performance targets will be measured on a single 8 GB laptop acting as both client and server. Hardware details will be recorded with every performance result, so measurements are interpreted in their test environment.

For the complete requirements, assumptions, risks and verification plan, see [`docs/requirements.md`](docs/requirements.md).

---

## API Overview

The planned REST endpoint inventory is documented in [`docs/api/endpoints.md`](docs/api/endpoints.md).

### booking-service — Port 8081

| Method | Endpoint | Purpose |
|---|---|---|
| `POST` | `/events` | Create an event and generate its seats |
| `GET` | `/events` | List all events |
| `GET` | `/events/{eventId}/seats` | Retrieve seat availability |
| `POST` | `/events/{eventId}/holds` | Hold one to four seats |
| `DELETE` | `/holds/{holdToken}` | Release a temporary hold |
| `POST` | `/bookings/confirm` | Create a PENDING booking from a valid hold; payment is not initiated in Day 13 |
| `GET` | `/bookings/{bookingId}` | Retrieve latest booking status and seat IDs; compares the supplied development `userId` header with the owner |

### Development identity and idempotency

- The `userId` header is a development-only caller identifier. Booking and hold ownership checks compare this value with the stored owner, but the value is not authenticated and can be spoofed. Do not expose these APIs in production until JWT or equivalent authentication supplies the caller identity from a trusted security context.
- For a confirmation retry, send the same `userId`, the same `Idempotency-Key`, and the identical request body. Surrounding whitespace on the identity and idempotency key is normalized. The idempotency scope is `(userId, endpoint, Idempotency-Key)`; a replay returns the original booking ID. A different key represents a different operation.
- The current Booking Service confirmation endpoint creates a `PENDING` booking only. It does not invoke Payment Service or create a payment operation yet.

### payment-service — Port 8082

| Method | Endpoint | Purpose |
|---|---|---|
| `POST` | `/charges` | Create or return the stored payment result |
| `GET` | `/charges/{bookingId}` | Retrieve payment status for reconciliation |

### notification-service — Port 8083

| Method | Endpoint | Purpose |
|---|---|---|
| `GET` | `/actuator/health` | Report service health |

---

## Kafka Event

The initial event contract is `booking.confirmed`.

- **Producer:** booking-service
- **Consumer:** notification-service
- **Topic:** `booking.confirmed`
- **Message key:** `bookingId`
- **Dead-letter topic:** `booking.confirmed.dlq`

The event includes:

- `eventId`
- `eventType`
- `eventVersion`
- `occurredAt`
- `correlationId`
- Booking details, including `bookingId`, `userId`, `eventId`, `seatIds` and `amountCents`

The event catalogue, payload schema, retry policy and consumer rules are documented in [`docs/events.md`](docs/events.md).

---

## Testing Strategy

Testing will focus on correctness, concurrency, idempotency, failure recovery and performance.

Planned verification includes:

- Unit tests using JUnit 5 and Mockito.
- Integration tests using Testcontainers.
- Concurrent seat-hold tests to verify all-or-nothing reservation behavior.
- Database constraint tests to verify that seats cannot be claimed by multiple active bookings.
- Booking confirmation retry tests using the same and different idempotency keys.
- Payment tests covering success, definitive failure, timeout and reconciliation.
- Transactional outbox tests covering publisher failure and recovery.
- Kafka consumer tests covering duplicate events, retries and dead-letter handling.
- Failure and recovery tests for Redis, PostgreSQL, Kafka and dependent services.
- Load tests using k6 to measure latency, throughput and seat correctness.

The test targets and failure scenarios are defined in [`docs/requirements.md`](docs/requirements.md) and [`docs/failure-modes.md`](docs/failure-modes.md).

### Booking Service — Local Test Commands

Run these commands from the `booking-service` directory.

**1. Run booking retrieval API tests**

```powershell
.\mvnw.cmd "-Dtest=BookingControllerWebMvcTest,BookingQueryServiceImplTest,BookingConfirmationServiceIntegrationTest" test
```

**2. Run the Event repository integration test**

```powershell
.\mvnw.cmd -Dtest=EventRepositoryIntegrationTest test
```

**3. Run the complete test suite**

```powershell
.\mvnw.cmd clean test
```

**4. Run the full Maven verification lifecycle**

```powershell
.\mvnw.cmd clean verify
```

PostgreSQL integration tests use Testcontainers. Docker must be available when these tests run.

---

## Project Documentation

The design and implementation decisions are maintained in the `docs/` directory.

| Document | Description |
|---|---|
| [`docs/progress.md`](docs/progress.md) | Day-by-day development progress |
| [`docs/requirements.md`](docs/requirements.md) | Problem statement, user stories, scope, NFRs, risks and test plan |
| [`docs/architecture.md`](docs/architecture.md) | System architecture, service boundaries and domain model |
| [`docs/database-schema.md`](docs/database-schema.md) | Database tables, ownership, constraints and indexes |
| [`docs/api/endpoints.md`](docs/api/endpoints.md) | REST endpoint inventory |
| [`docs/api/booking-service.yaml`](docs/api/booking-service.yaml) | Booking-service OpenAPI specification |
| [`docs/api/payment-service.yaml`](docs/api/payment-service.yaml) | Payment-service OpenAPI specification |
| [`docs/events.md`](docs/events.md) | Kafka event catalogue, schema, retries and DLQ |
| [`docs/failure-modes.md`](docs/failure-modes.md) | Dependency failure and recovery behavior |
| [`docs/diagrams/sequence-diagrams.md`](docs/diagrams/sequence-diagrams.md) | Booking, payment and reconciliation sequence diagrams |

### Architecture Decision Records

The key architecture decisions are recorded as ADRs:

- [`ADR-001: Redis Holds and Database Constraints`](docs/adr/ADR-001-redis-holds-and-database-constraints.md)
- [`ADR-002: Service Boundaries and Data Ownership`](docs/adr/ADR-002-service-boundaries-and-data-ownership.md)
- [`ADR-003: Transactional Outbox`](docs/adr/ADR-003-transactional-outbox.md)
- [`ADR-004: Idempotency Strategy`](docs/adr/ADR-004-idempotency-strategy.md)
- [`ADR-005: REST with Circuit Breaker`](docs/adr/ADR-005-rest-with-circuit-breaker.md)

---

## Current Project Status

### In Progress — Week 2: Implementation

- [x] Day 8: Created standalone Booking Service.
- [x] Configured Java 21, Spring Boot 4.2.1 and Maven Wrapper.
- [x] Established Booking Service package structure.
- [x] Configured PostgreSQL, Redis and Kafka application properties.
- [x] Prepared Docker Compose infrastructure.
- [x] Day 9: Implemented initial Flyway database migration.
- [x] Created booking-domain JPA entities.
- [x] Implemented Spring Data JPA repositories.
- [x] Configured PostgreSQL Testcontainers integration testing.
- [x] Verified Event repository persistence and retrieval.
- [x] Verified complete booking-service test suite.
- [x] Verified Maven `clean verify`.

**Day 9 outcome:** Booking Service persistence implementation and automated tests successfully verified.

### Day 10 — Event APIs, Validation and Service Layer

**Status: Completed and locally verified (December 21, 2026).**

- [x] Introduced `EventService` and `SeatAvailabilityService` interfaces with separate implementations.
- [x] Implemented `POST /events` to create events and generate seats.
- [x] Implemented `GET /events` to list events; an empty collection returns an empty array.
- [x] Preserved `GET /events/{eventId}/seats` for seat availability.
- [x] Added MVC tests for event creation/listing, empty listing, invalid input, malformed JSON and seat availability.
- [x] Added MVC coverage for consistent 400, 404, 500 and 503 error JSON responses and correlation-ID validation.
- [x] Updated the endpoint inventory and Booking Service OpenAPI specification.
- [x] Added request-scoped MDC correlation logging and cleanup.
- [x] Configured the application log pattern to include the correlation ID.
- [x] Added direct filter tests for generated/supplied IDs, invalid/duplicate IDs, Swagger/OpenAPI exclusions and MDC cleanup.
- [x] Verified correlation ID generation when missing, preservation of a valid UUID and rejection of a malformed UUID.
- [x] Ran the dedicated correlation filter tests and the complete Maven `clean verify` lifecycle locally.
- [x] Verified Swagger UI and `/v3/api-docs` load without manually supplying a correlation ID.
- [x] Verified event creation, event listing, seat retrieval, invalid-input handling and not-found handling locally.

**Day 10 outcome:** Completed and locally verified. Event API implementation, service-layer separation, validation and error handling, OpenAPI updates, correlation-ID handling, request-scoped MDC logging, automated tests and documentation are committed.

### Day 11 — Redis Seat Holds and Hold API

**Status: Completed and locally verified (December 21, 2026).**

- [x] Added Redis atomic seat-hold storage with a configurable five-minute TTL.
- [x] Added the documented hold endpoint with request validation and HTTP 409 conflict handling.
- [x] Added Redis integration, service and MVC tests.
- [x] Ran the targeted Day 11 tests locally; all passed.
- [x] Ran the complete Booking Service Maven `clean verify` lifecycle locally; it passed.
- [x] Manually verified successful holds, competing-holder conflict, HELD availability status and reacquisition after expiration.

**Day 11 outcome:** Completed and locally verified. See [`docs/progress.md`](docs/progress.md) for implementation and verification details.

### Day 12 — Release and CI

**Status: Completed and locally verified (December 21, 2026). GitHub Actions Booking Service CI passed.**

- [x] Added owner-checked Redis Lua compare-and-delete release.
- [x] Added `DELETE /holds/{holdToken}` with documented HTTP responses.
- [x] Added Redis, service and MVC tests for release, ownership and stale-token safety.
- [x] Added the Booking Service GitHub Actions workflow.
- [x] Ran the targeted Redis, service and MVC release tests locally.
- [x] Ran the complete Booking Service Maven `clean verify` lifecycle locally.
- [x] Manually verified owner release (HTTP 204), wrong-owner rejection (HTTP 403), repeated release (HTTP 404), expiry and stale-token protection.
- [x] Confirmed the Booking Service GitHub Actions workflow completed successfully.

### Day 13 — Booking Confirmation

**Status: Completed and locally verified (December 22, 2026). GitHub Actions Booking Service CI passed.**

- Added `POST /bookings/confirm` with hold ownership, token validation and the minimum remaining-TTL rule.
- Added transactional creation of a `PENDING` booking, durable booking-seat claims and the stored idempotency response.
- Added PostgreSQL conflict handling; the active-seat partial unique index remains the final protection against double booking.
- Redis hold cleanup runs only after the booking transaction commits. A cleanup failure does not undo a committed booking.
- The development price is configurable with `BOOKING_PRICE_PER_SEAT_CENTS`; the default of 1000 cents per seat is a placeholder, not a business price.
- Added integration coverage for successful confirmation and post-commit Redis cleanup, expired and wrong-token holds, wrong-owner holds, insufficient remaining TTL, idempotent replay and request-hash conflict, an existing `CONFIRMED` booking with an active seat claim, and a ten-thread database race after Redis state is removed.
- Added MVC coverage for mapping database constraint violations to HTTP 409 `SEAT_UNAVAILABLE`.

**Verification completed locally by the project owner on December 22, 2026:**
- [x] Ran the focused booking confirmation integration and controller tests.
- [x] Ran the complete Booking Service Maven `clean verify` lifecycle with Docker/Testcontainers available.
- [x] Verified the ten-thread database race creates exactly one booking and one active seat claim after Redis hold state is removed.
- [x] Verified the confirmation happy path, idempotent replay, conflicting idempotency request, expired/wrong-token/wrong-owner/insufficient-TTL holds and already-claimed seat behavior.
- [x] Verified the confirmation API flow locally.
- [x] Confirmed GitHub Actions Booking Service CI passed all 72 tests with zero failures and zero errors.

**Day 13 outcome:** Completed and locally verified. Booking confirmation, transaction-safe persistence, post-commit Redis cleanup, idempotency, database-enforced seat uniqueness, HTTP conflict handling, automated tests and project documentation are implemented, tested and committed.

### Day 14 — Hold Hardening and Week 2 Retrospective

**Status: Completed and locally verified (December 22, 2026).**

- [x] Added an MVC boundary test for a valid four-seat hold request.
- [x] Added a service-layer test proving a five-seat request is rejected before repository or Redis access.
- [x] Added a concurrent Redis integration test for two overlapping four-seat hold requests; it checks for one complete winner and no partial reservation by the losing request.
- [x] Reviewed the Week 2 backlog and recorded the retrospective in `docs/progress.md`.
- [x] Run the targeted controller, service and Redis integration tests locally.
- [x] Run the complete Booking Service Maven `clean verify` lifecycle.
- [ ] Publish the annotated `v0.1` tag after all required verification succeeds.

**Day 14 outcome:** The existing hold implementation is retained; additional boundary and concurrency coverage passed local verification. Booking Service GitHub Actions CI also passed (run #13). The annotated `v0.1` release tag remains a separate release follow-up.

### Next

- [ ] Day 15: Implement the Payment Service foundation and idempotent simulated charge API.

---

## Scope and Future Work

The initial version prioritizes booking correctness, payment idempotency and safe recovery.

The following are outside the initial implementation scope:

- Real payment gateway integration.
- Frontend or seat-map UI; Swagger UI is the interface.
- Single sign-on.
- Barcode tickets.
- Surge pricing.
- Multiple payment providers.
- Multi-region deployment and database sharding.
- A separate distributed hold-service.

Potential future enhancements include JWT authentication, rate limiting, admin dashboards, advanced monitoring, a virtual waiting room, cancellations and refunds, and multi-tier seat pricing.

---

## Engineering Principles

OneSeat follows these principles:

1. **Correctness before performance:** never trade seat ownership or payment safety for speed.
2. **Database-enforced invariants:** use PostgreSQL constraints as the final protection against duplicate active seat claims.
3. **Idempotent operations:** retries must not create duplicate bookings or payment operations.
4. **Explicit failure handling:** timeouts and unavailable dependencies must not be treated as definitive business failures.
5. **Independent service ownership:** each service owns its database and data model.
6. **Reliable event publishing:** booking confirmation and outbox creation must be atomic.
7. **Test-driven implementation:** validate failure scenarios and correctness, not just successful flows.

---

**OneSeat is being built as a practical backend engineering project to demonstrate how distributed services can preserve data correctness under concurrency, retries and partial failures.**

## Booking Service

The Booking Service is responsible for managing booking operations and seat reservation workflows in the OneSeat platform.

### Technology Stack

- Java 21
- Spring Boot 4.2.1
- Maven
- Spring Web
- Spring Data JPA
- PostgreSQL
- Spring Data Redis
- Apache Kafka
- Flyway
- Spring Boot Actuator

### Project Structure

```text
booking-service/
├── src/
│   ├── main/
│   │   ├── java/com/oneseat/booking/
│   │   │   ├── config/
│   │   │   ├── controller/
│   │   │   ├── service/
│   │   │   │   ├── EventService.java
│   │   │   │   ├── SeatAvailabilityService.java
│   │   │   │   └── impl/
│   │   │   │       ├── EventServiceImpl.java
│   │   │   │       └── SeatAvailabilityServiceImpl.java
│   │   │   ├── repository/
│   │   │   ├── entity/
│   │   │   ├── dto/
│   │   │   ├── exception/
│   │   │   ├── client/
│   │   │   ├── messaging/
│   │   │   └── BookingServiceApplication.java
│   │   └── resources/
│   │       ├── db/migration/
│   │       └── application.yml
│   └── test/
└── pom.xml
```

### Local Infrastructure

The project uses Docker Compose to run its local infrastructure:

- PostgreSQL
- Redis
- Apache Kafka (KRaft mode)

Start the infrastructure from the repository root:

```powershell
docker compose up -d
```

Check container status:

```powershell
docker compose ps
```

### Run the Booking Service

Navigate to the service directory:

```powershell
cd booking-service
```

Run using Maven Wrapper on Windows:

```powershell
.\mvnw.cmd spring-boot:run
```

### Service Information

| Property | Value |
|---|---|
| Service | Booking Service |
| Port | 8081 |
| Database | booking_db |
| Redis | localhost:6379 |
| Kafka | localhost:9092 |
| Health Endpoint | http://localhost:8081/actuator/health |

### Local Environment Variables

| Variable | Default |
|---|---|
| DB_URL | jdbc:postgresql://localhost:5432/booking_db |
| DB_USERNAME | postgres |
| DB_PASSWORD | postgres |
| REDIS_HOST | localhost |
| REDIS_PORT | 6379 |
| KAFKA_BOOTSTRAP_SERVERS | localhost:9092 |
| BOOKING_PRICE_PER_SEAT_CENTS | 1000 (development placeholder) |

These defaults are intended for local development only. Production credentials must be provided securely through environment-specific configuration.
