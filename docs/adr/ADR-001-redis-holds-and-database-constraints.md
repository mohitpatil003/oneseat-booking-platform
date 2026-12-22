# ADR-001: Redis Holds and Database Constraints

- Date: 2026-11-08
- Status: Accepted

## Context

OneSeat must prevent two users from reserving the same seat, even when many requests arrive concurrently.

Temporary seat holds need automatic expiration, while confirmed and pending bookings need durable protection against duplicate seat allocation.

Redis provides fast temporary reservation with TTL, but it must not be the source of truth for permanently booked seats.

## Decision

1. Store temporary seat holds in Redis with a five-minute TTL.
2. A user can hold a maximum of four seats per request.
3. Reserve all requested seats atomically. Partial reservations are not allowed.
4. Keep booking and booking-seat records in booking_db.
5. Enforce a partial unique index on `(event_id, seat_id)` where `released_at IS NULL`.
6. PENDING and CONFIRMED bookings retain their active seat claims.
7. FAILED and EXPIRED bookings release their claims by setting released_at in the same database transaction as the status change.
8. Redis holds are temporary coordination data. PostgreSQL is the source of truth for durable booking claims.

## Redis Key Contract

| Key | Value | TTL |
|---|---|---|
| `oneseat:hold:{<eventId>}:seat:<seatId>` | Owning `holdToken` | 300 seconds |
| `oneseat:hold:{<eventId>}:token:<holdToken>` | JSON metadata: `holdToken`, `eventId`, `userId`, `seatIds`, ISO-8601 `expiresAt` | 300 seconds |

The braces around `<eventId>` are Redis Cluster hash-tag syntax. Keys for one event share a hash slot so a Lua script can reserve or release a multi-seat hold atomically.

The API treats `holdToken` as an opaque value. Its internal format is `<eventId>.<randomUUID>`; the event prefix lets the release operation derive the Redis hash tag without scanning Redis or maintaining a cross-slot lookup key.

Hold creation must atomically verify that the token key and every requested seat key are absent, then create all seat keys and token metadata with the same 300-second TTL. If any key is already present, create none.

Release first reads the token metadata to identify the seat keys, then passes the metadata key and every seat key to one Lua script. The script rechecks that the metadata is unchanged, verifies the stored token and `userId`, and deletes a seat key only when its current value still equals the supplied `holdToken`. Token metadata is deleted only when it still matches the same metadata snapshot. If a seat has been acquired by a newer hold, its value does not match and it is left untouched.

Seat availability reads the seat key. A non-expired key means HELD. Redis expiry removes temporary holds automatically.

## Consequences

- Redis provides fast temporary reservation and automatic expiry.
- PostgreSQL protects durable seat ownership through constraints.
- Seat availability considers Redis holds and active booking-seat claims.
- A CONFIRMED booking claim is SOLD. A PENDING booking claim is HELD.
- Any active database claim is treated as unavailable even if its booking state is unexpectedly inconsistent; availability fails closed.
- Redis hold expiry must not make a seat available while an active PENDING or CONFIRMED booking-seat claim exists.
- Redis and PostgreSQL do not share a distributed transaction. The booking workflow must handle failures and reconciliation without assuming atomicity across them.

## Alternatives Considered

- PostgreSQL-only holds: rejected because temporary reservation and expiration are better handled separately from durable booking claims.
- Redis-only seat ownership: rejected because Redis is not the durable source of truth for confirmed bookings.
