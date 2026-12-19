# ADR-005: REST Communication with Circuit Breaker

- Date: 2026-11-08
- Status: Accepted

## Context

During booking confirmation, booking-service needs to request
payment processing from payment-service.

The booking workflow requires a response indicating whether
payment succeeded, definitively failed or remains unresolved.

Repeated calls to an unhealthy payment-service could increase
latency and make failures worse.

## Decision

Use synchronous REST communication from booking-service
to payment-service.

### Payment request

- Booking-service calls POST /charges.
- bookingId is passed as the payment idempotency key.
- Every request includes X-Correlation-Id.
- The payment request timeout is three seconds.
- Bounded retries reuse the same bookingId and idempotency key.

### Circuit breaker

Use a circuit breaker around booking-service calls to
payment-service.

The circuit breaker prevents repeated calls when the
payment-service is unhealthy.

Its thresholds and recovery settings will be configured
and validated during implementation.

### Unresolved outcomes

- A transport timeout does not prove payment failed.
- PROCESSING and TIMED_OUT remain unresolved payment states.
- Booking-service keeps the booking PENDING and retains
  active booking-seat claims.
- Reconciliation uses GET /charges/{bookingId}.
- A 404 response can trigger a safe POST retry with the
  same bookingId and idempotency key.

Kafka is used for booking confirmation notifications,
not for the synchronous payment request.

## Consequences

- The booking workflow can receive an immediate payment result.
- Circuit breaking protects booking-service from repeated
  calls to an unhealthy payment dependency.
- Payment-service availability affects confirmation latency.
- Unresolved payments require reconciliation.
- REST introduces synchronous service dependency and
  network-failure handling.

## Alternatives Considered

- Kafka-based asynchronous payment commands: rejected for
  the initial design because the confirmation flow requires
  a synchronous response when payment resolves promptly.
- REST without a circuit breaker: rejected because repeated
  calls to an unhealthy dependency can amplify failures.