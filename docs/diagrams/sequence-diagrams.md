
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
    B->>B: Validate Idempotency-Key and request hash

    B->>R: Validate hold token, owner and remaining TTL
    R-->>B: Valid hold

    Note over B: Require at least 10 seconds remaining

    B->>DB: Create PENDING booking and booking_seats
    DB-->>B: Booking transaction committed

    B->>P: POST /charges (bookingId as Idempotency-Key)

    alt Payment SUCCEEDED
        P-->>B: SUCCEEDED
        B->>DB: Transaction: CONFIRMED + outbox event
        DB-->>B: Transaction committed
        B->>R: Release temporary hold
        B-->>User: 201 Booking CONFIRMED

    else Definitive payment FAILED
        P-->>B: FAILED
        B->>DB: Transaction: FAILED + release seat claims
        DB-->>B: Transaction committed
        B->>R: Release temporary hold
        B-->>User: 201 Booking FAILED

    else Payment PROCESSING or TIMED_OUT
        P-->>B: PROCESSING or TIMED_OUT
        Note over B,DB: Keep booking PENDING and retain seat claims
        B-->>User: 202 Booking PENDING

    else Booking service HTTP timeout
        P--xB: Response not received within 3 seconds
        Note over B,DB: Keep booking PENDING and retain seat claims
        B-->>User: 202 Booking PENDING
    end

    Note over B,P: Reconciliation obtains the definitive payment result later
    Note over DB: Booking confirmation and outbox insertion are atomic
```

Notes:

- The same Idempotency-Key and request body return the original result.
- The same key with a different request body returns HTTP 409.
- Payment retries use bookingId as the payment idempotency key.
- A timeout must not automatically release the booking-seat claims.
- A definitive FAILED result releases the claims transactionally.
- A successful booking confirmation and its outbox event are committed in the same booking_db transaction.


## 3. Payment Failure

```mermaid
sequenceDiagram
    participant B as Booking Service
    participant P as Payment Service
    participant DB as booking_db
    participant R as Redis

    B->>P: POST /charges (bookingId as Idempotency-Key)

    alt Definitive payment failure
        P-->>B: FAILED
        B->>DB: Transaction: mark FAILED and release booking_seats
        DB-->>B: Transaction committed
        B->>R: Release temporary hold
        R-->>B: Hold released

    else Payment outcome unresolved
        P-->>B: PROCESSING or TIMED_OUT
        Note over B,DB: Keep booking PENDING and retain seat claims
        B->>B: Schedule or retry reconciliation

    else Payment request timeout
        P--xB: No response within configured timeout
        Note over B,DB: Do not assume payment failed
        B->>B: Keep booking PENDING
    end
```

Notes:

- Only a definitive FAILED result releases booking-seat claims.
- PROCESSING and TIMED_OUT are non-final payment states.
- An HTTP timeout from booking-service does not prove that payment failed.
- Reconciliation must be safe to execute repeatedly.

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

    loop For each stale booking
        B->>P: GET /charges/{bookingId}

        alt Payment SUCCEEDED
            P-->>B: SUCCEEDED
            B->>DB: Transaction: CONFIRMED + outbox event
            DB-->>B: Transaction committed
            B->>R: Release temporary hold

        else Payment FAILED
            P-->>B: FAILED
            B->>DB: Transaction: FAILED + release seat claims
            DB-->>B: Transaction committed
            B->>R: Release temporary hold

        else Payment PROCESSING or TIMED_OUT
            P-->>B: Unresolved payment status
            Note over B,DB: Keep PENDING and retain seat claims

        else No payment record found
            P-->>B: 404 Not Found
            B->>P: POST /charges using the same bookingId and Idempotency-Key
            P-->>B: Existing operation or new durable operation
            Note over B,DB: Do not mark FAILED or EXPIRED based on 404 alone
            Note over B,DB: Keep PENDING until the result is definitive
        end
    end

    Note over DB,K: Outbox publisher later publishes booking.confirmed
```

Notes:

- Reconciliation is idempotent.
- Concurrent sweepers must not apply the same state transition twice.
- A missing payment record must be handled using the same payment idempotency key.
- An unresolved payment result must never release the seat claim.
- The outbox publisher handles eventual Kafka delivery.