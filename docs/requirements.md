# OneSeat - Requirements

## 1. Problem statement
Popular events sell out in seconds. Naive booking systems oversell seats, double-charge
customers when payments time out, and fail under concurrent load. OneSeat guarantees
that a seat is sold exactly once, even with thousands of users competing for it.

## 2. Personas
- **Attendee:** wants to hold seats quickly and pay without being charged twice.
  Pain: crashes at checkout, lost holds, duplicate charges on retries.
- **Organizer:** wants to create events and see accurate seat inventory.
  Pain: oversold seats and wrong inventory during traffic bursts.
- **Admin:** wants to see system health, errors and throughput.
  Pain: unclear system state during failures.

## 3. User stories and acceptance criteria

### US-1 Browse seat availability (Attendee)
As an attendee, I want to see which seats are available so that I can pick seats.
- Given an event id, the API returns each seat as AVAILABLE, HELD or SOLD.
- An active Redis hold makes a seat HELD.
- A PENDING booking with an active booking-seat claim keeps the seat HELD.
- A CONFIRMED booking makes the seat SOLD.
- An expired Redis hold makes a seat AVAILABLE only when no active booking-seat claim exists.

### US-2 Hold seats (Attendee)
As an attendee, I want to hold up to 4 seats for 5 minutes so that nobody else can take them.
- A request for more than 4 seats is rejected.
- If any requested seat is unavailable, no seat is held (all or nothing).
- A successful hold returns a hold token and expires after 5 minutes.
- Under concurrent requests, two users never hold the same seat.

### US-3 Confirm a booking safely (Attendee)
As an attendee, I want to confirm my held seats with an Idempotency-Key so that retries never charge me twice.
- Confirm requires a valid hold token owned by the caller.
- Booking confirmation idempotency is scoped by `(user_id, endpoint, idempotency_key)`.
- A repeated request with the same user, endpoint, Idempotency-Key and request body returns the original stored HTTP response.
- Reusing the same idempotency scope with a different request body returns HTTP 409 Conflict.
- An idempotent replay returns the original stored response, even if the booking state has subsequently changed.
- Clients must use `GET /bookings/{bookingId}` to retrieve the latest booking status.
- Repeated confirmation requests must not initiate duplicate payment operations.
- Confirming after the hold has expired is rejected.
- Confirming with less than 10 seconds of hold time left is rejected.

### US-4 Handle payment failure (Attendee)
As an attendee, I want failed payments to free my seats without charging me so that I can try again.
- If payment succeeds, the booking is marked CONFIRMED.
- If payment definitively fails, the booking is marked FAILED and its booking-seat claims are released in the same database transaction.
- A payment is never charged twice for the same booking.
- PROCESSING and TIMED_OUT are non-final payment states. The booking remains PENDING while the payment outcome is unresolved.
- Only SUCCEEDED or definitive FAILED payment outcomes can move the booking out of PENDING.

### US-5 Release seats (Attendee, System)
As the system, I want expired and canceled temporary holds to return seats to the pool so that other buyers can book them.
- An expired Redis hold is removed automatically by its TTL.
- A seat becomes AVAILABLE only when no active booking-seat claim exists.
- Only the hold owner can release a temporary hold manually.
- Releasing a temporary hold must not release an active PENDING or CONFIRMED booking-seat claim.
- Releasing an old hold must never delete a newer owner's hold.
- FAILED and EXPIRED bookings release their booking-seat claims transactionally.

### US-6 Create an event (Organizer)
As an organizer, I want to create an event with seats so that attendees can book them.
- Creating an event with a seat count generates that many seats.
- Invalid input returns a clear error.

### US-7 View system metrics (Admin)
As an admin, I want to see booking, conflict and error counts so that I can judge system health.
- Metrics for holds, conflicts, confirmed bookings and payment failures are exposed.

## 4. Scope (MoSCoW)

### Must Have

- US-1 to US-6.
- Prevent oversold seats using Redis temporary holds and PostgreSQL active booking-seat constraints.
- Support all-or-nothing holds of up to four seats for five minutes.
- Implement idempotent booking confirmation.
- Implement payment idempotency using bookingId.
- Use a simulated payment provider.
- Preserve PENDING bookings during uncertain payment outcomes.
- Reconcile unresolved payment operations safely.
- Publish booking.confirmed through the transactional outbox.
- Maintain independent service data ownership.
- Input validation, secret protection and basic error logging.

### Should Have

- Notification consumer with idempotent processing.
- Kafka consumer retries and dead-letter topic.
- Scheduled reconciliation of stale PENDING bookings.
- A manual or operational recovery mechanism if scheduled reconciliation is not implemented.

### Could Have

- US-7 admin metrics and dashboards.
- Rate limiting on the hold endpoint.
- Virtual waiting room.
- JWT authentication.
- Cancellation and refunds after confirmation.
- Multi-tier seat pricing.
- Advanced monitoring and alerting.

### Won't Have in This Version

- Real payment gateway integration.
- Frontend or seat-map UI; Swagger UI is the interface.
- Single sign-on.
- Barcode tickets.
- Surge pricing.
- Multiple payment providers.
- Distributed hold-service separated from booking-service.

### Scope Guardrails

- Correctness takes priority over adding features.
- No feature may weaken seat ownership or payment idempotency.
- Safe payment reconciliation remains required even if scheduled automation is deferred.
- Input validation and secret protection are required even if rate limiting is deferred.
- Basic application and dependency error logs are required even if dashboards are deferred.

## 5. Non-functional requirements

Targets are provisional. They are re-checked against real measurements on Day 25.
Always record the hardware beside every result.

The scheduled stale-PENDING sweeper is a Should-have automation item, but safe payment reconciliation is required for correctness. If the scheduled sweeper is not implemented, a manual or operational recovery mechanism must still exist.

Rate limiting is a Should-have feature. Input validation and secret protection remain required security controls.

Metrics and dashboards are a Should-have feature. Basic application and dependency error logging must remain available for troubleshooting.

| ID     | Area                           | Target                                                                                                                                                                                                                                                                                                                         | How it is verified                                                                               |
|--------|--------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------|
| NFR-1  | Correctness                    | 0 oversold seats and 0 double charges in every load and chaos run                                                                                                                                                                                                                                                              | 200-thread concurrency test; k6 flash-sale run; SQL check that no seat has more than one booking |
| NFR-2  | Hold latency                   | p95 under 300 ms at target load                                                                                                                                                                                                                                                                                                | k6 results                                                                                       |
| NFR-3  | Confirm latency                | p95 under 500 ms when the simulated payment provider is healthy and payment processing takes 100 ms or less. If payment does not resolve within the 3-second request timeout, return 202 with booking status PENDING; measure this timeout path separately.                                                                    | k6 results for normal success and simulated timeout scenarios                                    |
| NFR-4  | Availability query latency     | p95 under 150 ms                                                                                                                                                                                                                                                                                                               | k6 results                                                                                       |
| NFR-5  | Throughput                     | 1,000 or more requests per second sustained for 60 seconds                                                                                                                                                                                                                                                                     | k6 results                                                                                       |
| NFR-6  | Idempotency                    | 100% of retries using the same user, endpoint and Idempotency-Key with an identical request body return the original stored HTTP response; 0 duplicate charges                                                                                                                                                                 | Integration tests with duplicate, concurrent and conflicting retries                             |
| NFR-7  | Resilience                     | No lost, duplicated or stuck bookings when a service, Redis, Kafka or Postgres restarts mid-flow                                                                                                                                                                                                                               | Chaos tests (Days 27 and 28)                                                                     |
| NFR-8  | Recovery                       | Stalled work resumes within 30 seconds of the dependency coming back                                                                                                                                                                                                                                                           | Chaos tests with timestamps                                                                      |
| NFR-9  | Hold expiry and reconciliation | Redis temporary holds expire according to their TTL. Seats without active database booking claims become AVAILABLE within 1 second. Where scheduled reconciliation is enabled, stale PENDING bookings are checked within 60 seconds. A booking with an unresolved payment outcome remains PENDING and retains its seat claims. | Integration tests with short Redis TTLs, simulated payment outcomes and reconciliation tests     |
| NFR-10 | Security                       | No secrets in the repository; all input is validated. If hold-endpoint rate limiting is implemented, requests above the configured limit return HTTP 429.                                                                                                                                                                      | Gitleaks scan; input-validation tests; rate-limit tests when enabled                             |
| NFR-11 | Observability                  | Basic application and dependency error logging must be available. When metrics are implemented, expose holds, conflicts, bookings, payment failures and Kafka consumer lag.                                                                                                                                                    | Log checks; Prometheus endpoint and metric checks when metrics are enabled                       |
| NFR-12 | Operability                    | The whole system starts with one command and deploys to Kubernetes from manifests                                                                                                                                                                                                                                              | README walkthrough on a clean checkout                                                           |

## 6. Assumptions, constraints and out of scope

### Assumptions
- One region and one Postgres server hosting a separate database per service (booking_db, payment_db, notification_db); no multi-region.
- booking_db is the source of truth for sold seats. Redis only holds temporary seat holds.
- Payment is a simulated provider with configurable latency, failures and timeouts. No real money moves.
- An event has up to 10,000 seats. A hold covers up to 4 seats and lasts 5 minutes.
- All servers use UTC. Hold expiry uses Redis TTL, not clocks compared in application code.
- Users are identified by a user id in the request. JWT authentication is a Could item.
- Load test numbers come from a single 8 GB laptop acting as both client and server, so they are indicative, not production numbers.
- The initial booking-service to payment-service HTTP request has a configured timeout of 3 seconds.
- Confirmation is rejected unless at least 10 seconds of Redis hold TTL remain before payment initiation.
- The 10-second minimum is a safety margin, not a guarantee that Redis TTL cannot expire during all payment processing or reconciliation.
- Once a PENDING booking and its booking-seat claims are committed in booking_db, those claims continue to protect the seats even if the Redis hold expires.
- An unknown payment outcome remains PENDING until reconciliation establishes a definitive result.

### Constraints
- Stack: Java 21, Spring Boot 4.2.1, PostgreSQL, Redis, Kafka, Docker, Kubernetes.
- Free and open-source tools only; AI code generation through cloud APIs.
- Time budget: 12 hours a week for 5 weeks (60 hours).
- Memory: the laptop runs one of three modes at a time (daily development, Kubernetes, pipeline and monitoring).

### Out of scope
- Single sign-on, barcode tickets, surge pricing and a seat-map UI.
- A real payment gateway and real email or SMS delivery (both are mocked).
- Multi-region deployment and database sharding (discussed in the README as future work only).

## 7. Top 5 risks and mitigations

| #  | Risk                                                                     | Likelihood | Impact | Mitigation                                                                                                                                                                                    |
|----|--------------------------------------------------------------------------|------------|--------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| R1 | Concurrency bugs in hold and confirm logic take longer than planned      | High       | High   | Write tests first; run a 10-thread race test from Day 13 and the full 200-thread test on Day 22; keep the database unique constraint as the final safety net; review all locking code by hand |
| R2 | 8 GB laptop memory limits load tests and Kubernetes                      | High       | Medium | Use the memory modes; cap Kafka and JVM heaps; lower virtual users; record hardware; use the cut list                                                                                         |
| R3 | AI-generated code hides bugs or invents APIs                             | High       | High   | Commit before each agent run; require tests; check library names against official docs; review payment, locking and SQL code line by line                                                     |
| R4 | Scope and schedule slip (12 h a week alongside a job and interview prep) | Medium     | High   | Weekly retro; cut from the bottom of the cut list; never cut concurrency tests, load numbers or the README                                                                                    |
| R5 | AI API limits, outages or an empty balance block coding days             | Medium     | Medium | Keep a second provider key; write prompts small; do documentation and tests on days the API is down                                                                                           |

## 8. Test and measurement plan

### Test types
| Type                 | Tools                                             | Covers                                        |
|----------------------|---------------------------------------------------|-----------------------------------------------|
| Unit                 | JUnit 5, Mockito                                  | Business rules, state transitions             |
| Integration          | Testcontainers (Postgres, Redis, Kafka)           | Hold, confirm, idempotency, outbox, consumers |
| Concurrency          | ExecutorService with CountDownLatch (200 threads) | NFR-1: exactly one winner per seat            |
| Load                 | k6                                                | NFR-2 to NFR-5                                |
| Chaos                | docker stop, process kill, under load             | NFR-7 and NFR-8                               |
| Security and quality | Gitleaks, Trivy, JaCoCo                           | NFR-10, image and secret scanning, coverage   |

### How measurements are taken
- Record hardware, git commit, k6 script name and date next to every result.
- Warm up for 30 seconds, then measure for 60 seconds. Run each scenario 3 times and report the median p95.
- Compare the naive version (check, then insert, no hold, no constraint) with the fixed version at 100, 500 and 1,000 virtual users.
- Save results as load-tests/results/YYYY-MM-DD-label.md. Never quote a number that is not saved there.

### Failure scenarios
| ID    | Scenario                                                                      | Expected behavior                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                          |
|-------|-------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| FS-1  | Redis restarts while holds exist                                              | Temporary Redis holds are lost. Seats without active booking-seat claims become AVAILABLE. PENDING and CONFIRMED booking-seat claims remain protected by PostgreSQL. New confirmation attempts using missing holds are rejected. No seat is double-sold.                                                                                                                                                                                                                                                                                                   |
| FS-2  | Client retries confirm while the first request is still running               | Only one request is processed; the other waits or returns the same result                                                                                                                                                                                                                                                                                                                                                                                                                                                                                  |
| FS-3  | Payment succeeds but the response times out                                   | The original confirmation response is replayed for retries using the same idempotency scope. No second charge is initiated. The client retrieves the latest booking status using GET /bookings/{bookingId}.                                                                                                                                                                                                                                                                                                                                                |
| FS-4  | booking-service crashes after the booking commit but before the Kafka publish | The outbox publisher sends the event after restart; no event is lost                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       |
| FS-5  | Kafka is down for 60 seconds                                                  | Outbox rows accumulate, then drain after recovery; no bookings are affected                                                                                                                                                                                                                                                                                                                                                                                                                                                                                |
| FS-6  | Consumer receives the same message twice                                      | The processed-events table makes it a no-op                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                |
| FS-7  | Poison message fails every retry                                              | It moves to the dead-letter topic after the maximum attempts                                                                                                                                                                                                                                                                                                                                                                                                                                                                                               |
| FS-8  | Postgres restarts during confirm                                              | The transaction rolls back; the hold stays until TTL; a retry succeeds                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     |
| FS-9  | Hold expires while payment is in flight                                       | Confirmation only starts payment if at least 10 seconds of hold TTL remain. If Redis TTL later expires, the committed PENDING booking-seat claim continues to protect the seat. An unresolved payment outcome remains PENDING and the seat claim is retained until reconciliation.                                                                                                                                                                                                                                                                         |
| FS-10 | 1,000 users request the same seat at once                                     | Exactly one succeeds; the rest get 409 quickly                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                             |
| FS-11 | Expiry sweeper runs on two instances at once                                  | Each stale booking is expired exactly once                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                 |
| FS-12 | Same idempotency key sent with a different request body                       | Rejected with a clear error; nothing is charged                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            |
| FS-13 | payment-service is down or slow during confirm                                | Booking-service applies the configured timeout and circuit breaker. If the payment outcome is uncertain, the booking remains PENDING and its seat claims are retained. After recovery, the sweeper reconciles payment status. Definitive failure releases the seat claims; success confirms the booking.                                                                                                                                                                                                                                                   |
| FS-14 | booking-service retries a payment call after a timeout                        | payment-service returns the stored result for the same key; the customer is charged once                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
| FS-15 | Payment succeeded but booking-service crashed before saving CONFIRMED         | On restart, the stale PENDING sweeper calls GET /charges/{bookingId}. If payment succeeded, it confirms the booking and writes the outbox event in the same database transaction. If payment failed, it marks the booking FAILED and releases the seat claims. Unknown outcomes remain PENDING for another reconciliation attempt. If GET /charges/{bookingId} returns 404, booking-service retries POST /charges using the same booking ID as the idempotency key. It must not mark the booking FAILED or EXPIRED solely because the lookup returned 404. |
| FS-16 | notification-service is down                                                  | Events wait in Kafka and are delivered after recovery; bookings are unaffected                                                                                                                                                                                                                                                                                                                                                                                                                                                                             |

## 9. Architecture style

OneSeat is built as three independent Maven projects in one repository (no shared parent pom or shared library):

- **booking-service:** events, seats, Redis holds, bookings, idempotency records and the transactional outbox. It keeps the hold and the booking together so the database unique constraint prevents oversell.
- **payment-service:** a simulated payment provider with its own database and an idempotent charge API keyed by booking id.
- **notification-service:** a Kafka consumer with retries, a dead-letter topic and a processed-events table.

Rules:
- Each service owns its database. No service reads another service's tables.
- Services communicate only through REST (booking to payment, with timeout, bounded retries and a circuit breaker) and Kafka (booking.confirmed).
- Every call carries a correlation id header.
- The stale-PENDING sweeper reconciles with payment-service before expiring a booking.
- An API gateway is a Could-have item. If rate limiting is implemented before an API gateway is introduced, it will be handled by booking-service.
