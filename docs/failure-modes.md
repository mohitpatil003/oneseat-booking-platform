
# OneSeat - Failure Mode Analysis

## 1. Purpose

This document defines how OneSeat behaves when infrastructure
dependencies or services become slow, unavailable, duplicated
or produce out-of-order messages.

The main goals are:

- Prevent oversold seats.
- Prevent duplicate charges.
- Avoid lost booking confirmations.
- Recover safely after dependency failures.
- Preserve idempotency across retries.

## 2. Failure Mode Matrix

| Component | Slow | Down | Duplicate | Out of order |
|---|---|---|---|---|
| Redis | Hold operation times out; do not report success without confirmation | Existing temporary holds may be lost; confirmation rejects missing holds | Atomic reservation prevents two owners acquiring the same seat | Compare-and-delete prevents an old hold owner releasing a newer hold |
| PostgreSQL | Apply query and transaction timeouts; do not return success before commit | Transactions roll back; retain Redis hold until its TTL or safe release | Unique constraints and idempotency records prevent duplicate claims | Conditional state transitions prevent stale updates overwriting newer states |
| Kafka | Consumer lag and outbox backlog increase | Outbox rows remain pending and are published after recovery | Consumer checks processed_events and ignores duplicate event IDs | Same booking key preserves order within a partition; state/version checks protect future event types |
| Payment service | Apply a 3-second timeout, bounded retry and circuit breaker | Booking remains PENDING if payment outcome is uncertain; reconcile after recovery | Same booking ID returns the stored charge result | Late successful payment results must not be overwritten by an earlier timeout |
| Notification service | Consumer lag increases | Events remain in Kafka until consumer recovery | processed_events makes duplicate processing a no-op | Initial design has one business event type; future event types require version and sequence checks |

## 3. Redis Failure Scenarios

### Redis slow

- Hold requests must have a bounded timeout.
- Do not report a successful hold unless Redis confirms the complete reservation.
- Return a dependency error when the operation cannot be completed safely.

### Redis down

- Redis may lose temporary hold keys after restart.
- Missing holds must cause new confirmation attempts using those holds to be rejected.
- Temporary holds that existed only in Redis become unavailable for further confirmation.
- Seats without active booking-seat claims become AVAILABLE.
- Existing PENDING and CONFIRMED booking-seat claims remain protected by PostgreSQL.
- A PENDING booking must remain protected even if its original Redis hold key no longer exists.
- Releasing an old hold must never affect a newer hold owned by another user.

### Duplicate operations

- Use atomic Redis reservation operations.
- Use ownership checks when releasing holds.
- Releasing an old hold must not delete a newer owner's hold.

### Out-of-order operations

- A delayed release must not delete a newly created hold.
- Use an ownership token and atomic compare-and-delete operation.

## 4. PostgreSQL Failure Scenarios

### PostgreSQL slow

- Configure transaction and query timeouts.
- Do not return booking success before the database commits.
- Avoid starting payment when the required booking transaction has not committed.

### PostgreSQL down

- The booking transaction rolls back.
- The temporary Redis hold remains until TTL or safe release.
- Client retries must use the same idempotency key.
- No booking should be reported as CONFIRMED without a successful commit.

### Duplicate operations

- Unique constraint on (event_id, seat_id) for active booking claims.
- Idempotency records protect repeated confirmation requests.
- Payment requests use booking ID as the payment idempotency key.

### Out-of-order operations

- Use conditional status transitions.
- Do not allow FAILED or EXPIRED updates to overwrite CONFIRMED.
- Use transactions when releasing booking-seat claims.

## 5. Kafka Failure Scenarios

### Kafka slow

- Outbox rows accumulate in booking_db.
- Publisher retries with bounded backoff.
- Booking confirmation remains independent of notification delivery.
- Notification-service uses bounded in-consumer retries with 1, 2 and 4 second backoff delays, as defined in docs/events.md.
- The affected partition is delayed during the retry sequence.
- The original Kafka offset is not committed until successful notification processing or successful DLQ publication.

### Kafka down

- Outbox events remain unpublished.
- Publisher resumes after Kafka recovery.
- Bookings are not rolled back because notification delivery is unavailable.

### Duplicate delivery

- The same event may be published more than once.
- notification-service checks processed_events.
- Previously processed event IDs are ignored.

### Out-of-order delivery

- Messages with the same bookingId key are routed to the same partition.
- Kafka preserves order within a partition.
- Future event types require version or sequence validation.

## 6. Payment Service Failure Scenarios

### Payment service slow

- Booking-service uses a 3-second request timeout.
- Bounded retries use the same booking ID as the idempotency key.
- Circuit breaker prevents repeated calls to an unhealthy dependency.

### Payment service down

- Do not assume payment failed merely because the service is unavailable.
- Keep an uncertain booking PENDING.
- Reconcile payment status after recovery using GET /charges/{bookingId}.

### Payment state lifecycle

- Payment-service persists PROCESSING before executing the simulated payment.
- PROCESSING means the payment operation is in progress.
- TIMED_OUT means the outcome is unresolved; it is not proof that no charge occurred.
- SUCCEEDED is a definitive successful payment result.
- FAILED is a definitive failure result where no charge was made.
- PROCESSING and TIMED_OUT may transition to SUCCEEDED or FAILED after reconciliation.
- SUCCEEDED and FAILED are final states and must not be overwritten by a stale retry.
- Booking-service keeps the booking PENDING and retains its booking-seat claims while payment is PROCESSING or TIMED_OUT.
- A transport timeout from booking-service does not automatically change payment-service's persisted status.
- If GET /charges/{bookingId} returns 404, booking-service safely retries POST /charges with the same bookingId and Idempotency-Key.
- Repeated payment requests must never initiate a second charge for the same booking ID.
- Reconciliation operations must be safe to execute more than once.

### Duplicate payment requests

- Payment-service uses booking ID as its idempotency key.
- Repeated requests return the stored result.
- Same key with a different amount or request body returns a conflict.
- Never execute a second charge for the same booking.

### Out-of-order payment results

- A timeout is not a definitive payment failure.
- A late successful payment response must be reconciled.
- Conditional state transitions prevent stale results from overwriting confirmed state.

## 7. Notification Service Failure Scenarios

### Notification service slow

- Kafka consumer lag increases.
- Messages remain available in Kafka.
- Booking confirmation is unaffected.

### Notification service down

- Kafka retains unconsumed messages according to topic retention.
- Consumer resumes after service recovery.
- Notification processing must remain idempotent.

### Duplicate messages

- Check processed_events before processing.
- Ignore events already recorded as processed.
- Preserve the original event ID during DLQ replay.

### Out-of-order messages

- Initial scope contains booking.confirmed only.
- Future event types require ordering and version checks.
- Older events must not overwrite newer notification state.

## 8. Recovery Summary

| Failure | Recovery behavior |
|---|---|
| Redis recovery | Lost holds are not restored; clients can create new holds |
| PostgreSQL recovery | Rolled-back operations can be retried idempotently |
| Kafka recovery | Pending outbox events are published |
| Payment recovery | Stale PENDING bookings are reconciled |
| Notification recovery | Consumer resumes processing retained messages |

## 9. Important Correctness Rules

1. Redis is not the source of truth for sold seats.
2. PostgreSQL booking-seat claims protect confirmed and pending bookings.
3. Payment retries always use the same booking ID.
4. Ambiguous payment timeouts never automatically release seat claims.
5. Booking confirmation and outbox insertion happen in one transaction.
6. Kafka consumers are idempotent.
7. External notification delivery must account for duplicate attempts.
8. Recovery operations must be safe when executed more than once.

## 10. Verification

These scenarios will be tested during implementation and chaos testing.

Related requirements:

- FS-1 to FS-16 in docs/requirements.md.
- NFR-1: Correctness.
- NFR-6: Idempotency.
- NFR-7: Resilience.
- NFR-8: Recovery.

The recovery time and correctness targets are requirements to
measure, not assumed implementation results.
