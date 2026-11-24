
# OneSeat - Kafka Event Catalogue

## 1. Purpose

This document defines the Kafka topics, event keys, message schemas,
producer and consumer responsibilities, retry policy and dead-letter
handling used by OneSeat.

Kafka is used for asynchronous communication between booking-service
and notification-service.

Booking confirmation must not depend on notification-service availability.

## 2. Topic Catalogue

| Property | Value |
|---|---|
| Main topic | booking.confirmed |
| Dead-letter topic | booking.confirmed.dlq |
| Producer | booking-service |
| Consumer | notification-service |
| Message key | bookingId |
| Event type | booking.confirmed |
| Serialization | JSON |
| Source | booking_db outbox_events |
| Consumer database | notification_db |

## 3. Event Publishing Flow

1. Booking-service confirms a booking.
2. Booking status and outbox event are saved in the same PostgreSQL transaction.
3. Outbox publisher reads unpublished events.
4. Publisher sends the event to Kafka.
5. After successful acknowledgement, the outbox row is marked published.
6. Notification-service consumes the event.
7. Consumer processes the notification and records the event ID.

The outbox publisher may publish an event more than once if Kafka
acknowledges a message but the publisher crashes before recording
the acknowledgement in PostgreSQL.

Consumers must therefore be idempotent.

## 4. Topic: booking.confirmed

### Producer

booking-service.

### Consumer

notification-service.

### Message key

bookingId.

All messages for the same booking use the same Kafka key.
Kafka routes the same key to the same partition, preserving
partition order for that key.

### Purpose

Notifies the attendee after a booking is successfully confirmed.

### Event Schema

```json
{
  "eventId": "event-uuid",
  "eventType": "booking.confirmed",
  "occurredAt": "2026-11-07T10:30:00Z",
  "correlationId": "correlation-uuid",
  "booking": {
    "bookingId": "booking-uuid",
    "userId": "user-123",
    "eventId": "event-uuid",
    "seatIds": [
      "seat-uuid-1",
      "seat-uuid-2"
    ],
    "amountCents": 5000
  }
}
```

### Field Definitions

| Field | Type | Description |
|---|---|---|
| eventId | UUID | Unique event identifier |
| eventType | String | Event type |
| occurredAt | Timestamp | UTC event creation time |
| correlationId | UUID | Distributed tracing identifier |
| booking.bookingId | UUID | Confirmed booking |
| booking.userId | String | Attendee identifier |
| booking.eventId | UUID | Event being booked |
| booking.seatIds | UUID array | Confirmed seats |
| booking.amountCents | Long | Booking amount in cents |

## 5. Event Versioning

The initial event contract is version 1.

Future incompatible schema changes must introduce a new event version
and a migration or compatibility strategy.

Consumers must ignore unknown optional fields.

Do not silently change the meaning or type of an existing field.

## 6. Retry Policy

Notification consumer uses a bounded retry policy.

| Attempt | Delay |
|---|---|
| Initial delivery | Immediate |
| Retry 1 | 1 second |
| Retry 2 | 2 seconds |
| Retry 3 | 4 seconds |
| After maximum retries | Send to DLQ |

The delays and maximum attempts are proposed initial values.
They must be configurable.

Retries apply to transient failures such as temporary database
unavailability or notification provider errors.

Permanent validation errors should not be retried indefinitely.

## 7. Dead Letter Topic

Topic: booking.confirmed.dlq

A message is sent to the DLQ after exhausting the configured retries.

The DLQ record must preserve:

- Original event ID
- Original topic
- Original message key
- Original event payload
- Failure reason
- Attempt count
- Failure timestamp

DLQ messages require investigation before replay.

Replaying a message must preserve its original event ID so
consumer idempotency remains effective.

## 8. Consumer Idempotency

notification-service owns the processed_events table.

The consumer uses:

- event_id
- topic
- processed_at

Processing rules:

1. Receive Kafka event.
2. Check processed_events for event_id and topic.
3. If already processed, acknowledge and ignore.
4. Otherwise process the notification.
5. Record the event as processed.
6. Commit the Kafka offset only after successful processing.

The notification operation and processed-event record should be
committed atomically where possible.

If notification delivery is external and cannot participate in the
database transaction, use a stable notification idempotency key or
document the remaining delivery limitation.

## 9. Ordering Guarantees

Kafka guarantees ordering within a partition, not across partitions.

Using bookingId as the message key keeps messages for the same
booking on the same partition.

The initial system publishes one business event type:
booking.confirmed.

If future event types are added, consumers must validate event
identity and version before applying state changes.

## 10. Failure Handling

| Failure | Expected behavior |
|---|---|
| Kafka unavailable | Outbox events remain unpublished and are retried |
| Publisher crashes | Unpublished events are sent after recovery |
| Duplicate event | Consumer ignores an already processed event |
| Consumer unavailable | Messages remain in Kafka |
| Consumer database unavailable | Message is retried |
| Poison message | Message moves to DLQ after maximum retries |
| DLQ replay | Original event ID is preserved |

## 11. Scope

Included:

- booking.confirmed
- booking.confirmed.dlq
- Transactional outbox
- Idempotent notification consumer
- Bounded retry policy

Not included:

- booking.cancelled
- payment.failed
- Multiple notification channels
- Event sourcing

These may be considered in future versions.
