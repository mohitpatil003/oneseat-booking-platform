# OneSeat - Architecture

## Repository structure

One Git repository containing three independent Maven projects. There is no root pom.xml,
no parent pom and no shared library.

```text
oneseat-booking-platform/
|-- README.md
|-- docker-compose.yml         shared infrastructure only (Postgres, Redis, Kafka)
|-- infra/postgres/            init-databases.sql (booking_db, payment_db, notification_db)
|-- docs/                      requirements, architecture, adr/, api/, diagrams/
|-- k8s/                       infra/, booking-service/, payment-service/, notification-service/
|-- load-tests/                k6 scripts and results/
|-- .github/workflows/         one workflow per service
|-- booking-service/           standalone project, port 8081, com.oneseat.booking
|-- payment-service/           standalone project, port 8082, com.oneseat.payment
|-- notification-service/      standalone project, port 8083, com.oneseat.notification
```

## Independence rules

- Each service has its own pom.xml (Spring Boot starter parent), Maven wrapper, Dockerfile, CI workflow and README.
- Each service owns one database and its own Flyway migrations.
- Services never import each other's classes. They meet only through REST and Kafka.
- Configuration comes from environment variables, with defaults in application.yml.
- Every service call carries an X-Correlation-Id header.

## Correlation ID and request logging

- Every incoming business HTTP request receives an effective correlation ID. If the caller does not supply one, the receiving service generates a UUID.
- A supplied correlation ID must be a single canonical UUID. Malformed or duplicate values are rejected.
- Swagger UI and OpenAPI documentation routes are excluded from correlation ID processing so the documentation remains accessible without a caller-provided header.
- The Booking Service stores the effective ID as a request attribute, returns it in the `X-Correlation-Id` response header, and places it in SLF4J MDC for request-scoped logging.
- MDC is cleared in a `finally` block after request processing, including exceptional completion, to prevent values leaking across reused servlet threads.
- Downstream REST calls and Kafka events must preserve the originating correlation ID when those integrations are implemented.
- A correlation ID connects application logs for a logical request; it is not an authorization credential or an OpenTelemetry trace ID.


Note: the service folders and docker-compose.yml are created from Day 8 onwards (booking-service Day 8, payment-service Day 16, notification-service Day 20).

## System diagram

```mermaid
flowchart LR
    client["Client: Swagger UI, k6"]

    subgraph booking["booking-service :8081"]
        b_api["REST API: events, seats, holds, bookings"]
        b_out["Outbox publisher"]
    end

    subgraph payment["payment-service :8082"]
        p_api["REST API: charges"]
    end

    subgraph notification["notification-service :8083"]
        n_cons["Kafka consumer"]
    end

    subgraph pg["Postgres container"]
        bdb[("booking_db")]
        pdb[("payment_db")]
        ndb[("notification_db")]
    end

    Redis[("Redis: temporary seat holds")]
    kafka[["Kafka: booking.confirmed, booking.confirmed.dlq"]]

    client -->|"REST"| b_api
    b_api -->|"holds with TTL"| redis
    b_api --> bdb
    b_api -->|"POST /charges, timeout, retries, circuit breaker"| p_api
    p_api --> pdb
    b_out -->|"reads outbox"| bdb
    b_out -->|"publishes"| kafka
    kafka -->|"consumes"| n_cons
    n_cons --> ndb
```

Reading the diagram:
- Solid arrows inside a service box are that service's own work. Arrows between services are the only allowed communication: REST from booking to payment, and Kafka from booking to notification.
- Each service reaches only its own database. One Postgres container hosts all three.
- Redis is used only by booking-service.

## Service boundaries

|            | booking-service                                                     | payment-service                         | notification-service          |
|------------|---------------------------------------------------------------------|-----------------------------------------|-------------------------------|
| Port       | 8081                                                                | 8082                                    | 8083                          |
| Database   | booking_db                                                          | payment_db                              | notification_db               |
| Owns       | Events, seats, holds (Redis), bookings, idempotency records, outbox | Payments and charge idempotency         | Processed events              |
| REST API   | Events, seats, holds, bookings                                      | POST /charges, GET /charges/{bookingId} | Health only                   |
| Calls      | payment-service (REST), Redis, Kafka                                | Nothing                                 | Kafka                         |
| Publishes  | booking.confirmed                                                   | Nothing                                 | Nothing                       |
| Consumes   | Nothing                                                             | Nothing                                 | booking.confirmed             |
| Must never | Read payment_db                                                     | Read booking_db                         | Read booking_db or payment_db |

GET /charges/{bookingId} exists so booking-service can reconcile a stale PENDING booking (FS-15).

## Project and package layout

Each service is a standalone Maven project with its own pom.xml and Maven wrapper.

### Layer responsibilities

| Layer      | Responsibility                                           |
|------------|----------------------------------------------------------|
| controller | Handles HTTP requests and responses only                 |
| service      | Declares business service interfaces                   |
| service/impl | Implements business logic and transaction boundaries  |
| dto        | Contains request and response DTOs                       |
| entity     | Contains persistence entities                            |
| repository | Contains database queries and persistence operations     |
| mapper     | Converts between entities and DTOs                       |
| exception  | Contains service-specific exceptions and error handling  |
| config     | Contains service configuration                           |
| common     | Contains shared utilities within the service             |
| redis      | Contains Redis-related code where needed                 |
| client     | Contains REST clients for external services where needed |
| messaging  | Contains Kafka messaging code where needed               |
| provider   | Contains payment provider integration where needed       |
| mail       | Contains email functionality where needed                |

### Dependency direction

```mermaid
flowchart TD
    controller --> service
    service --> repository
    service --> mapper
    service --> client
    service --> redis
    service --> messaging
    repository --> entity
    mapper --> entity
    mapper --> dto
    controller --> dto
    service --> dto
```

Dependencies must remain within the service. Entities must not depend on other layers. Services return DTOs, never entities.

### booking-service

```text
booking-service/
  src/
    main/
      java/com/oneseat/booking/
        controller/
        service/
          impl/
        dto/
        entity/
        repository/
        mapper/
        exception/
        config/
        common/
        redis/
        client/
        messaging/
      resources/
        application.yml
        db/migration/
    test/
      java/com/oneseat/booking/
        controller/
        service/
        repository/
```

### payment-service

```text
payment-service/
  src/
    main/
      java/com/oneseat/payment/
        controller/
        service/
          impl/
        dto/
        entity/
        repository/
        mapper/
        exception/
        config/
        common/
        provider/
      resources/
        application.yml
        db/migration/
    test/
      java/com/oneseat/payment/
        controller/
        service/
        repository/
```

### notification-service

```text
notification-service/
  src/
    main/
      java/com/oneseat/notification/
        controller/
        service/
          impl/
        dto/
        entity/
        repository/
        mapper/
        exception/
        config/
        common/
        messaging/
        mail/
      resources/
        application.yml
        db/migration/
    test/
      java/com/oneseat/notification/
        controller/
        service/
        repository/
```

### API endpoints

The Day 5 endpoint inventory is maintained in [docs/api/endpoints.md](api/endpoints.md). OpenAPI request/response schemas, validation rules and detailed error responses are part of Day 6.

### Naming conventions

| Component    | Naming        |
|--------------|---------------|
| Controller   | XxxController |
| Service interface | XxxService |
| Repository   | XxxRepository |
| Request DTO  | XxxRequest    |
| Response DTO | XxxResponse   |
| Mapper       | XxxMapper     |
| Exception    | XxxException  |

Service implementations use the `XxxServiceImpl` naming convention and belong in `service/impl/`. Controllers depend on service interfaces, not implementation classes. Implementations own business logic and transaction boundaries and use constructor injection. Do not create empty service abstractions without a real business responsibility.

### Test layout

Test packages mirror the corresponding main packages.

- Controllers: WebMvcTest.
- Services: Mockito unit tests.
- Repositories: Testcontainers.
- Integration tests: Testcontainers where infrastructure integration is required.

Each service also has src/main/resources/application.yml and db/migration/ for its own Flyway files.

## Domain model by owning service

### booking-service

```mermaid
classDiagram
    class Event {
        UUID id
        String name
        Instant startsAt
        int seatCount
    }
    class Seat {
        UUID id
        UUID eventId
        String label
    }
    class Hold {
        <<Redis>>
        String token
        UUID eventId
        String userId
        String seatIds
        Instant expiresAt
    }
    class Booking {
        UUID id
        UUID eventId
        String userId
        BookingStatus status
        long amountCents
        Instant createdAt
    }
    class BookingStatus {
        <<enumeration>>
        PENDING
        CONFIRMED
        FAILED
        EXPIRED
    }
    class BookingSeat {
        UUID bookingId
        UUID eventId
        UUID seatId
        Instant releasedAt
    }
    class IdempotencyRecord {
        String key
        String endpoint
        String userId
        String requestHash
        int responseStatus
        String responseBody
        Instant createdAt
    }
    class OutboxEvent {
        UUID id
        UUID aggregateId
        String type
        String payload
        Instant createdAt
        Instant publishedAt
    }

    Event "1" --> "*" Seat : has
    Hold "0..*" --> "1" Event : belongs to
    Hold "0..1" --> "1..4" Seat : temporarily reserves
    Booking "1" --> "*" BookingSeat : covers
    Seat "1" --> "*" BookingSeat : claimed over time
    Booking --> BookingStatus
```

### payment-service

```mermaid
classDiagram
    class Payment {
        UUID id
        UUID bookingId
        String idempotencyKey
        String requestHash
        long amountCents
        PaymentStatus status
        String providerRef
        Instant createdAt
        Instant updatedAt
    }
    class PaymentStatus {
        <<enumeration>>
        PROCESSING
        SUCCEEDED
        FAILED
        TIMED_OUT
    }

    Payment --> PaymentStatus

```

`Payment.idempotencyKey` uses the booking ID as its idempotency key. A repeated request for the same booking ID must return the stored payment instead of charging again.

### notification-service

```mermaid
classDiagram
    class ProcessedEvent {
        UUID eventId
        String topic
        Instant processedAt
    }
```

## Day 5 design decisions

- A Seat has no stored status. `SOLD` means it belongs to a `CONFIRMED` booking; `HELD` means a hold exists in Redis or the seat is claimed by a `PENDING` booking; otherwise it is `AVAILABLE`.
- Hold exists only in Redis, as a key with a five-minute TTL. It is not stored in PostgreSQL.
- `booking_seats` stores one row per seat in a booking. The partial unique index on `(event_id, seat_id)` where `released_at IS NULL` permits only one active claim. `PENDING` and `CONFIRMED` rows remain active; `FAILED` and `EXPIRED` rows are released by setting `released_at` in the same transaction as the status change.
- Booking confirmation idempotency is scoped by `(user_id, endpoint, idempotency_key)`. Reusing the same key and endpoint with a different request body is rejected.
- Payment is idempotent by booking ID. Payment-service creates and persists a PROCESSING record before executing the simulated payment. Repeated requests with the same booking ID and request hash return the existing payment operation without creating another charge. A different request hash returns HTTP 409. TIMED_OUT is an unresolved, non-final state and must be reconciled before booking-seat claims are released.
- The booking confirmation and its outbox event are committed in the same booking_db transaction.
- `ProcessedEvent` makes notification consumption idempotent. A repeat of the same event ID and topic is ignored.
- Each service owns its database. There are no cross-database foreign keys.
- IDs are UUIDs generated by the application.


## Day 6 - API and messaging design references

The following documents define the communication contracts
and failure-handling behavior for OneSeat.

| Document | Responsibility |
|---|---|
| docs/api/booking-service.yaml | Booking-service REST API contract |
| docs/api/payment-service.yaml | Payment-service REST API contract |
| docs/events.md | Kafka topic, event schema, retry and DLQ design |
| docs/diagrams/sequence-diagrams.md | Hold, confirm, payment failure, hold expiry and reconciliation flows |
| docs/failure-modes.md | Dependency failure and recovery behavior |

### Communication rules

- Booking-service communicates with payment-service through REST.
- Booking-service publishes booking.confirmed through the transactional outbox.
- Notification-service consumes booking.confirmed through Kafka.
- Every inter-service REST call carries X-Correlation-Id.
- Kafka messages carry the correlation ID in their event envelope.
- Booking confirmation requires an Idempotency-Key.
- Payment-service uses booking ID as its idempotency key.
- Payment timeouts with unknown outcomes are reconciled instead of automatically marking bookings FAILED.

### Booking and payment state consistency

A booking is marked CONFIRMED only after a successful payment result is established and the booking database transaction commits.

A definitive payment failure releases the active booking-seat claims.

An ambiguous payment outcome keeps the booking PENDING until reconciliation establishes the result.

The booking-seat unique constraint remains the final database protection against duplicate active seat claims.
