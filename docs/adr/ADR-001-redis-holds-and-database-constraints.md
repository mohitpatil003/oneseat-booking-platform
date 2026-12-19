# ADR-001: Redis Holds and Database Constraints

- Date: 2026-11-08
- Status: Accepted

## Context

OneSeat must prevent two users from reserving the same seat,
even when many requests arrive concurrently.

Temporary seat holds need automatic expiration, while confirmed
and pending bookings need durable protection against duplicate
seat allocation.

Redis provides fast temporary reservation with TTL, but it must
not be the source of truth for permanently booked seats.

## Decision

1. Store temporary seat holds in Redis with a five-minute TTL.
2. A user can hold a maximum of four seats per request.
3. Reserve all requested seats atomically. Partial reservations
   are not allowed.
4. Keep booking and booking-seat records in booking_db.
5. Enforce a partial unique index on
   (event_id, seat_id) WHERE released_at IS NULL.
6. PENDING and CONFIRMED bookings retain their active seat claims.
7. FAILED and EXPIRED bookings release their claims by setting
   released_at in the same database transaction as the status change.
8. Redis holds are temporary coordination data. PostgreSQL is
   the source of truth for durable booking claims.

## Consequences

- Redis provides fast temporary reservation and automatic expiry.
- PostgreSQL protects durable seat ownership through constraints.
- Seat availability must consider both Redis holds and active
  booking-seat claims.
- Redis and PostgreSQL do not share a distributed transaction.
  The booking workflow must handle failures and reconciliation
  without assuming atomicity across both systems.
- A Redis hold expiring must not make a seat available when an
  active PENDING or CONFIRMED booking-seat claim still exists.

## Alternatives Considered

- PostgreSQL-only holds: rejected because temporary reservation
  and expiration are better handled separately from durable claims.
- Redis-only seat ownership: rejected because Redis is not the
  durable source of truth for confirmed bookings.