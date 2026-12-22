# ADR-004: Idempotency Strategy

- Date: 2026-11-08
- Status: Accepted

## Context

Clients may retry booking confirmation because of network failures, timeouts or lost responses.

Payment requests may also be repeated when booking-service does not receive a definitive response.

Repeated requests must not create duplicate bookings or charge the same booking more than once.

## Decision

Use separate idempotency strategies for booking and payment.

### Booking confirmation

- The client supplies an Idempotency-Key header.
- The key is scoped by user and endpoint.
- The database enforces uniqueness using `(user_id, endpoint, idempotency_key)`.
- A user cannot retrieve another user's stored idempotent response.
- Store the request hash and original HTTP response, including the response status and body.
- Repeating the same idempotency scope with the same request body returns the original stored HTTP response.
- Reusing the same idempotency scope with a different request body returns HTTP 409 Conflict.
- An idempotent replay returns the original stored response even if the booking state has subsequently changed.
- Clients must use `GET /bookings/{bookingId}` to retrieve the latest booking status.
- Replaying a confirmation request must never initiate another payment operation.

### Payment processing

- `bookingId` is used as the payment idempotency key.
- payment-service enforces uniqueness on booking_id and idempotency_key.
- Persist a PROCESSING payment record before invoking the simulated provider.
- Repeated requests with the same bookingId and request hash return the existing payment operation.
- The same key with a different request hash returns HTTP 409 Conflict.

### Payment uncertainty

PROCESSING and TIMED_OUT are unresolved, non-final states.

Booking-service must retain the PENDING booking and its active seat claims until a definitive payment outcome is established.

A timeout must not be treated as proof that payment failed.

If payment lookup returns 404, booking-service safely retries `POST /charges` with the same bookingId and idempotency key.

## Consequences

- Repeated booking confirmation requests do not create duplicate bookings.
- Repeated payment requests do not initiate another charge.
- Request hashes detect conflicting use of an idempotency key.
- Payment reconciliation is required for uncertain outcomes.
- Booking and payment idempotency are handled independently.

## Alternatives Considered

- No idempotency: rejected because network retries could create duplicate operations.
- Random payment idempotency keys per request: rejected because retries would not identify the original operation.
- Treating timeouts as payment failures: rejected because the payment may have succeeded despite a lost response.
