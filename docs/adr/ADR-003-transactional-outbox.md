# ADR-003: Transactional Outbox

- Date: 2026-11-08
- Status: Accepted

## Context

After a booking is successfully confirmed, the system must
publish a booking.confirmed event to Kafka.

Updating the booking database and publishing to Kafka are
two separate operations.

If the database transaction succeeds but Kafka publication
fails, the event could be lost.

If Kafka publication succeeds but the database transaction
fails, consumers could receive an event for a booking that
was never confirmed.

## Decision

Use the transactional outbox pattern in booking-service.

1. Update the booking status to CONFIRMED.
2. Insert the corresponding outbox event.
3. Commit both operations in the same booking_db transaction.
4. A separate publisher reads unpublished outbox records.
5. Publish the event to Kafka.
6. Mark the outbox record as published after successful
   Kafka publication.

The initial event is:

- Topic: booking.confirmed
- Message key: bookingId
- Event identifier: outbox event ID

Notification-service processes the event idempotently by
recording processed event IDs.

## Consequences

- Booking confirmation and event creation are atomic within
  booking_db.
- Kafka downtime does not roll back a confirmed booking.
- Unpublished outbox records remain available for retry.
- The publisher may publish an event more than once.
- Consumers must be idempotent.

The design provides reliable at-least-once event publication;
it does not claim end-to-end exactly-once delivery.

## Alternatives Considered

- Direct Kafka publication inside the booking transaction:
  rejected because a database transaction cannot atomically
  commit a Kafka message.
- Publishing after the database commit without an outbox:
  rejected because a process crash could lose the event.