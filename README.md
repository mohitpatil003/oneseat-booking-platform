# OneSeat

**A seat is sold exactly once, even when thousands of users compete for it.**

OneSeat is a backend-focused event seat-booking platform designed to handle concurrent reservations safely, prevent overselling, and avoid duplicate payment operations.

The project focuses on backend engineering concepts such as concurrency control, database constraints, idempotency, distributed service communication, failure recovery, and performance testing.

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

| Category | Technology |
|---|---|
| Language | Java 21 |
| Backend | Spring Boot 3 |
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
- Inter-service REST requests carry an X-Correlation-Id header.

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

    Redis[("Redis")]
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