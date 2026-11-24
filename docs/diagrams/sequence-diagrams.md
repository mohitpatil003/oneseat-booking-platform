
# OneSeat - Sequence Diagrams

## 1. Hold Seats

```mermaid
sequenceDiagram
    actor User as Attendee
    participant B as Booking Service
    participant DB as booking_db
    participant R as Redis

    User->>B: POST /events/{eventId}/holds
    B->>B: Validate user and requested seats
    B->>DB: Check event and active booking claims
    DB-->>B: Seat information

    B->>R: Atomically reserve all seats (TTL 5 min)

    alt All seats available
        R-->>B: Hold created
        B-->>User: 201 Created + hold token
    else Any seat unavailable
        R-->>B: Reservation rejected
        B-->>User: 409 Conflict
    end
```

Notes:

- Maximum four seats per hold.
- Hold TTL is five minutes.
- Redis reservation must be atomic for all requested seats.
- A failed reservation must not leave partial holds.
- Database active booking claims must also be checked.

## 2. Confirm Booking

```mermaid
sequenceDiagram
    actor User as Attendee
    participant B as Booking Service
    participant R as Redis
    participant DB as booking_db
    participant P as Payment Service

    User->>B: POST /bookings/confirm
    Note over B: Validate Idempotency-Key and request hash

    B->>R: Validate hold token, owner and remaining TTL
    R-->>B: Valid hold

    Note over B: Require at least 10 seconds remaining

    B->>DB: Create PENDING booking and booking_seats
    DB-->>B: Booking transaction committed

    B->>P: POST /charges (bookingId as Idempotency-Key)
    P->>P: Execute idempotent simulated payment
    P-->>B: SUCCEEDED

    B->>DB: Transaction: CONFIRMED + outbox event
    DB-->>B: Transaction committed

    B->>R: Release temporary hold
    B-->>User: Booking CONFIRMED
```

Notes:

- Repeated confirmation with the same key and same body returns the original result.
- Same key with a different request body returns HTTP 409.
- Booking confirmation must never create a second charge.
- Booking status and outbox event must be committed together.

## 3. Payment Failure

```mermaid
sequenceDiagram
    participant B as Booking Service
    participant P as Payment Service
    participant DB as booking_db
    participant R as Redis

    B->>P: POST /charges
    P->>P: Execute simulated payment
    P-->>B: Definitive FAILED result

    B->>DB: Transaction: mark booking FAILED
    B->>DB: Release booking_seats claims
    DB-->>B: Transaction committed

    B->>R: Release temporary hold
    R-->>B: Hold released
```

Notes:

- Definitive payment failure changes the booking to FAILED.
- FAILED bookings no longer claim seats.
- Release of the booking-seat claims must be transactional.
- Ambiguous transport timeout is not a definitive payment failure.
- Unknown outcomes remain PENDING until reconciled.

## 4. Hold Expiry

```mermaid
sequenceDiagram
    actor User as Attendee
    participant R as Redis
    participant B as Booking Service
    participant DB as booking_db

    Note over R: Five-minute hold TTL expires
    R-->>R: Hold key expires automatically

    B->>R: Check hold during availability request
    R-->>B: Hold does not exist

    B->>DB: Check active booking-seat claim
    DB-->>B: Return booking status

    alt No active booking claim
        B-->>User: Seat AVAILABLE
    else PENDING or CONFIRMED booking exists
        B-->>User: Seat remains unavailable
    end
```

Notes:

- Redis TTL removes expired temporary holds.
- PENDING booking claims must not be freed just because Redis expires.
- CONFIRMED bookings remain SOLD.
- Seats without active claims become AVAILABLE.

## 5. Stale PENDING Reconciliation

```mermaid
sequenceDiagram
    participant S as Scheduled Sweeper
    participant B as Booking Service
    participant DB as booking_db
    participant P as Payment Service
    participant R as Redis
    participant K as Kafka

    S->>B: Find stale PENDING bookings
    B->>DB: Query stale PENDING records
    DB-->>B: Return booking IDs

    B->>P: GET /charges/{bookingId}
    P-->>B: Return payment status

    alt Payment SUCCEEDED
        B->>DB: Transaction: CONFIRMED + outbox event
        DB-->>B: Commit successful
        B->>R: Release temporary hold
        Note over K: Outbox publisher later publishes booking.confirmed
    else Payment FAILED
        B->>DB: Transaction: FAILED + release seat claims
        B->>R: Release temporary hold
    else No charge confirmed and expiry policy reached
        B->>DB: Transaction: EXPIRED + release seat claims
        B->>R: Release temporary hold
    else Payment outcome unknown
        B->>DB: Keep booking PENDING
        Note over B,P: Retry reconciliation later
    end
```

Notes:

- Reconciliation must be idempotent.
- Concurrent sweepers must not process the same state transition twice.
- An unknown payment result must not release the seat claim.
- The outbox publisher handles eventual Kafka delivery.
