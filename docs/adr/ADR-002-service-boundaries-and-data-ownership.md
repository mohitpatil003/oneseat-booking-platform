# ADR-002: Service Boundaries and Data Ownership

- Date: 2026-11-08
- Status: Accepted

## Context

OneSeat contains event management, seat reservation, payment
processing and notification responsibilities.

These responsibilities have different data ownership and
processing requirements.

Separating services by clear business and data ownership
boundaries avoids shared database access and unnecessary
coupling.

## Decision

The application will contain three independent services.

### booking-service

**Responsibilities:**
- Events and seats
- Temporary Redis holds
- Bookings and booking-seat claims
- Booking idempotency records
- Transactional outbox events

**Database:** `booking_db`
**Port:** `8081`

### payment-service

Owns:
- Payment operations
- Payment idempotency
- Payment status and provider reference

**Database:** `payment_db`
**Port:** `8082`

### notification-service

Owns:
- Kafka event consumption
- Processed event records
- Notification processing

**Database:** `notification_db`
**Port:** `8083`

### Service boundary rules

- Each service is an independent Maven project.
- Each service owns its database.
- Services cannot directly access another service's database.
- No cross-database foreign keys are allowed.
- Services communicate through REST and Kafka.
- No shared application library or shared service entities.

### Why holds and bookings stay together

Hold management and booking management remain inside booking-service.

Both participate in the same seat reservation lifecycle. Separating them would introduce additional network calls and consistency problems when converting temporary holds into durable booking-seat claims.

Keeping them together allows booking-service to coordinate Redis holds and booking database transactions.

## Consequences

- Each service has clear ownership of its data.
- Service boundaries reduce direct database coupling.
- Independent deployment and testing become possible.
- Three services introduce additional infrastructure and operational complexity.
- Booking-service remains responsible for coordinating temporary holds and durable seat claims.

## Alternatives Considered

- A single monolithic service: rejected for this project's service-boundary and independent ownership goals.
- A separate hold-service: rejected because holds and bookings share the same seat reservation lifecycle.
- Shared database across services: rejected because it creates direct data coupling.
