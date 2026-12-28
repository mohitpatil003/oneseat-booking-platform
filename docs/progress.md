# Progress Log

## Week 1 – Requirements and Architecture

**Focus:** Define the project requirements, user personas, user stories, MVP scope, non-functional requirements, system architecture, database design, API contracts, failure scenarios and architecture decisions.

### Day 1 – Development Environment and Repository Setup

**Completed:**
- [x] Installed and configured development tools.
- [x] Verified Docker setup.
- [x] Created the GitHub repository.
- [x] Connected Gemini with IntelliJ.

**Next:** Day 2 – Define personas, user stories, acceptance criteria, and MoSCoW scope.

---

### Day 2 – Requirements and User Stories

**Completed:**
- [x] Created `docs/requirements.md`.
- [x] Defined the problem statement and user personas.
- [x] Documented 7 user stories with acceptance criteria.
- [x] Established the initial MoSCoW scope.

**Next:** Day 3 – Define numeric NFR targets, assumptions, constraints, risks, and test and measurement plans.

---

### Day 3 – Non-Functional Requirements and Risk Analysis

**Completed:**
- [x] Defined numeric non-functional requirements and performance targets.
- [x] Documented assumptions, constraints, and out-of-scope items.
- [x] Identified the top 5 project risks.
- [x] Created a test and measurement plan covering failure scenarios.

**Next:** Day 4 – Create the Mermaid architecture diagram, module boundaries, and domain model.

---

### Day 4 – System Architecture and Domain Model

**Completed:**
- [x] Created the Mermaid system architecture diagram for three services.
- [x] Defined service boundaries and responsibilities.
- [x] Documented per-service package structures.
- [x] Designed the domain model for Event, Seat, Hold, Booking, Payment, IdempotencyRecord, and OutboxEvent in `docs/architecture.md`.

**Next:** Day 5 – Design database schemas, constraints, indexes, and draft API endpoints.

---

### Day 5 – Database Design and API Inventory

**Completed:**
- [x] Designed database tables and ownership for `booking_db`, `payment_db`, and `notification_db`.
- [x] Defined database constraints and indexes.
- [x] Created the initial REST endpoint inventory in `docs/api/endpoints.md`.
- [x] Documented service-level data ownership.

**Next:** Day 6 – Create OpenAPI specifications, Kafka event catalogue, sequence diagrams, and failure-mode documentation.

---

### Day 6 – API Contracts, Event Catalogue and Failure Modes

**Completed:**
- [x] Created OpenAPI specifications for Booking Service and Payment Service.
- [x] Documented Kafka events, topics, keys, schemas, retries, and DLQ strategy.
- [x] Created five sequence diagrams covering hold, confirmation, payment failure, hold expiry, and stale PENDING reconciliation.
- [x] Documented failure scenarios involving Redis, PostgreSQL, Kafka, Payment Service, and Notification Service.

**Next:** Day 7 – Create Architecture Decision Records, review MVP scope, and complete the Week 1 retrospective.

---

### Day 7 – Architecture Decision Records and MVP Review

**Completed:**
- [x] Created five Architecture Decision Records covering:
  - [x] Redis holds and database constraints.
  - [x] Service boundaries and data ownership.
  - [x] Transactional outbox.
  - [x] Idempotency strategy.
  - [x] REST communication and circuit breaker.
- [x] Reviewed and refined MVP scope using MoSCoW.
- [x] Committed requirements and architecture decisions.

**Next:** Complete the Week 1 retrospective, then begin Day 8 – Booking Service Initial Setup.

---

### Week 1 Retrospective

#### What went well
- Defined the project problem, personas, and user stories with acceptance criteria.
- Established measurable non-functional requirements and performance targets.
- Designed the three-service architecture and service ownership.
- Designed database schemas, constraints, and indexes for all three services.
- Defined REST API contracts and Kafka event structures.
- Documented failure scenarios and recovery behaviour.
- Created five Architecture Decision Records.

#### Challenges
- Maintaining consistency between temporary Redis holds and durable PostgreSQL seat claims.
- Handling ambiguous payment outcomes when requests time out.
- Managing service boundaries and data ownership in a microservices architecture.
- Keeping the MVP scope realistic within the available development time.

#### Lessons learned
- Database constraints must enforce seat ownership as the final safety mechanism.
- Idempotency is essential for safe retries.
- A payment timeout does not necessarily mean payment failure.
- Transactional outbox prevents losing booking confirmation events.
- Each service must own its data and database.

#### Improvements for Week 2
- Implement Booking Service before starting the other services.
- Build one feature at a time.
- Write tests for important business rules and failure scenarios.
- Verify database constraints and API contracts during implementation.
- Avoid adding features outside the agreed MVP scope.

#### Week 1 Outcome

Completed the initial requirements and architecture design, documented five architecture decisions, reviewed the MVP scope, and established the technical foundation for implementation.

---

## Week 2 – Implementation

**Focus:** Implement the Booking Service incrementally, starting with project setup, database design, domain entities, repositories, API development, Redis-based seat holds, booking confirmation, and automated testing.

### Day 8 – Booking Service Initial Setup

**Completed:**
- [x] Created an independent Booking Service Maven project using Java 21 and Spring Boot 4.2.1.
- [x] Configured the initial project dependencies and Maven Wrapper.
- [x] Established the base package structure and Spring Boot application entry point.
- [x] Configured application properties for PostgreSQL, Redis, Kafka, Flyway and Actuator.
- [x] Added the initial Flyway migration placeholder.
- [x] Added the application context test.
- [x] Prepared Docker Compose infrastructure for PostgreSQL, Redis and Kafka.
- [x] Updated README with Booking Service setup and execution instructions.


**Verification:** Completed and locally verified.

- [x] Verified Maven dependency resolution.
- [x] Verified application startup.
- [x] Verified local infrastructure.

**Next:** Day 9 – Implement the Booking Service database schema, domain entities, repositories and persistence tests.

---

### Day 9 – Booking Persistence and Integration Testing

**Completed:**
- [x] Implemented the initial PostgreSQL schema using Flyway migration `V1__initial_schema.sql`.
- [x] Created JPA entities for Event, Seat, Booking, BookingSeat, IdempotencyRecord and OutboxEvent.
- [x] Implemented Spring Data JPA repositories.
- [x] Configured Hibernate schema validation using `ddl-auto: validate`.
- [x] Configured PostgreSQL, Redis and Kafka Testcontainers in the booking-service integration test base.
- [x] Configured dynamic Spring properties to connect the application to the Testcontainers instances.
- [x] Implemented `InfrastructureIntegrationTest` to verify PostgreSQL, Redis and Kafka connectivity.
- [x] Implemented `EventRepositoryIntegrationTest` to verify event persistence and retrieval using PostgreSQL.
- [x] Kept integration-test infrastructure isolated within the booking-service test setup.

**Verification:** Completed and locally verified.
- [x] PostgreSQL connectivity test passed.
- [x] Redis connectivity test passed.
- [x] Kafka connectivity test passed.
- [x] Event repository integration test passed.
- [x] Complete booking-service test suite passed using Maven `clean verify`.

**Day 9 Outcome:** Booking Service persistence and integration-test infrastructure configured and verified with PostgreSQL, Redis and Kafka Testcontainers.

**Next:** Day 10 – Continue implementing the next Booking Service functionality according to the project plan.

---

### Day 10 – Event APIs, Validation and Service Layer

**Completed:**
- [x] Introduced `EventService` and `SeatAvailabilityService` interfaces with separate `EventServiceImpl` and `SeatAvailabilityServiceImpl` implementations under `service/impl/`.
- [x] Kept `EventController` dependent on service interfaces and retained the existing seat-availability behaviour.
- [x] Implemented `POST /events` to create an event and generate the requested seats.
- [x] Implemented `GET /events` to list all events using response DTOs; an empty event collection returns an empty JSON array.
- [x] Kept `GET /events/{eventId}/seats` for seat availability.
- [x] Added the event-listing operation to `EventService` and implemented it in `EventServiceImpl` using `EventRepository.findAll()`.
- [x] Kept event creation transactional and event listing read-only transactional.
- [x] Updated the authoritative endpoint inventory and Booking Service OpenAPI contract for `GET /events`.
- [x] Added MVC tests for successful event creation and listing, empty listing, request validation, malformed JSON, seat availability, not-found error formatting and invalid correlation IDs.
- [x] Added service tests for event listing and the empty-result case.
- [x] Updated `CorrelationIdFilter` so Swagger UI resources and `/v3/api-docs` are accessible without an `X-Correlation-Id` header.
- [x] Updated business API handling to generate a UUID when the header is missing, preserve a valid supplied UUID, and reject invalid or duplicate header values with HTTP 400.
- [x] Added tests for generated correlation IDs, duplicate headers, Swagger/OpenAPI filter bypass and normal business endpoint filtering.
- [x] Retained the Springdoc OpenAPI dependency; removing it would remove Swagger UI and API documentation.
- [x] Added request-scoped SLF4J MDC handling to Booking Service and clear the correlation ID from MDC in a `finally` block after request processing.
- [x] Configured the application log level pattern to include the MDC correlation ID.
- [x] Expanded direct filter tests for generated and supplied IDs, invalid and duplicate headers, Swagger/OpenAPI bypass, MDC visibility during request processing, and MDC cleanup after exceptions.
- [x] Documented correlation ID semantics and the planned REST/Kafka propagation contract.

**Open follow-ups (not blocking Day 10 completion):**
- [ ] Apply the same correlation ID policy when Payment and Notification Services are implemented.
- [ ] Implement downstream correlation ID propagation as part of the respective service integrations.

**Verification:** Completed and locally verified.

- [x] Ran `.\mvnw.cmd -Dtest=CorrelationIdFilterTest test`; MDC setup and cleanup tests pass.
- [x] Ran `.\mvnw.cmd clean verify` from `booking-service`; the complete test suite and Maven verification lifecycle pass.
- [x] Verified Swagger UI at `/swagger-ui/index.html` and OpenAPI at `/v3/api-docs` load without a manually supplied correlation ID.
- [x] Verified the event API happy path: `POST /events` creates an event and requested seats; `GET /events` lists events; `GET /events/{eventId}/seats` returns generated seats.
- [x] Verified invalid event input returns HTTP 400 and an unknown event returns HTTP 404.
- [x] Verified correlation ID behavior: a missing header generates an ID, a valid UUID is preserved, and a malformed UUID is rejected with HTTP 400.

**Day 10 Outcome:** Completed and locally verified. Event APIs, service-layer separation, validation, consistent exception responses, OpenAPI documentation, correlation-ID generation and validation, request-scoped MDC logging, automated tests and project documentation are implemented and committed.

**Next:** Day 11 – Redis seat holds and hold API.

---

### Day 11 – Redis Seat Holds and Hold API

**Completed:**
- [x] Added `CreateHoldRequest` and `HoldResponse` DTO records. Requests are limited to one through four unique seat IDs.
- [x] Added `POST /events/{eventId}/holds` using the existing Booking Service OpenAPI contract and required `userId` header.
- [x] Added `SeatHoldService` and `SeatHoldServiceImpl`; the service validates the event and seat ownership, rejects existing active PostgreSQL booking-seat claims, and coordinates Redis hold creation.
- [x] Added `RedisSeatHoldStore` using a Redis Lua script with `SET NX PX`. The script checks all seat keys and the token metadata key before writing, making multi-seat reservation atomic.
- [x] Stored the hold token as the value of each seat key and stored JSON metadata under the token key. All keys use the event hash tag specified in ADR-001 and share the same TTL.
- [x] Added configurable `HOLD_TTL`, defaulting to five minutes.
- [x] Added HTTP 409 `SEAT_UNAVAILABLE` handling for a seat already held or durably claimed. Missing `userId` and invalid hold requests return HTTP 400.
- [x] Added Redis-only Testcontainers coverage for first-holder-wins, TTL expiration, reacquisition after expiry and all-or-nothing multi-seat holds.
- [x] Added service tests for success, Redis conflict, missing events and active database seat claims.
- [x] Added MVC tests for HTTP 201, HTTP 409, validation failures and the required `userId` header.

**Verification:** Completed and locally verified.
- [x] Ran `RedisSeatHoldStoreIntegrationTest`, `SeatHoldServiceTest` and `SeatHoldControllerWebMvcTest`; all targeted tests passed.
- [x] Ran the complete Booking Service Maven `clean verify` lifecycle; it passed.
- [x] Manually verified the hold API flow: first holder succeeds, a competing holder receives HTTP 409, seat availability reports HELD while the hold is active, and the seat can be acquired after TTL expiry.
- [x] Verified the documented request validation and multi-seat all-or-nothing behavior.

**Day 11 Outcome:** Completed and locally verified. Redis-based temporary seat holds, atomic multi-seat acquisition, HTTP conflict handling, automated tests and project documentation are implemented and committed.

**Next:** Day 12 – Implement owner-checked hold release and Booking Service CI.

---

### Day 12 – Hold Release and CI

**Completed:**
- [x] Changed newly created hold tokens to the routable format `<eventId>.<randomUUID>`. The API continues to treat the token as an opaque value; the event prefix identifies the Redis Cluster hash slot without scanning Redis.
- [x] Added a Redis Lua release script that rechecks the exact metadata snapshot, verifies the stored token and owner, and deletes only seat keys whose values still match the released token.
- [x] Passed the metadata key and all seat keys explicitly to the release script; all keys share the event hash tag.
- [x] Added `DELETE /holds/{holdToken}` using the existing OpenAPI contract and required `userId` header.
- [x] Added HTTP 403 handling for a caller that does not own the hold; missing or expired holds return HTTP 404.
- [x] Added Redis integration coverage for successful release, wrong-owner rejection, expired/malformed tokens and stale-token protection for a newer seat owner.
- [x] Added service and MVC tests for release success, ownership rejection, not-found handling and missing `userId`.
- [x] Added `.github/workflows/booking-service-ci.yml` for Java 21 and Maven `clean verify`, triggered by Booking Service changes and pull requests, with a manual trigger.
- [x] Updated ADR-001 and README to document release semantics and the completed verification status.

**Verification:** Completed and locally verified. GitHub Actions Booking Service CI passed.
- [x] Ran the targeted Redis, service and MVC release tests; all passed.
- [x] Ran the complete Booking Service Maven `clean verify` lifecycle; it passed.
- [x] Manually verified owner release returns HTTP 204 and the released seats become AVAILABLE.
- [x] Verified a different user receives HTTP 403 and cannot release the hold.
- [x] Verified repeating a successful release returns HTTP 404.
- [x] Verified an expired hold can be reacquired and an old token cannot release the newer user's hold.
- [x] Confirmed the Booking Service GitHub Actions workflow completed successfully (run #1).

**Day 12 Outcome:** Completed and locally verified. Owner-checked Redis hold release, REST API handling, automated tests, stale-token protection and Booking Service CI are implemented, tested and documented.

**Next:** Day 13 – Continue Booking Service implementation according to the project plan.

---

### Day 13 – Booking Confirmation and Database-Enforced Seat Claims

**Completed:**
- [x] Added `POST /bookings/confirm` with `userId`, `Idempotency-Key` and a request body containing the opaque hold token.
- [x] Added atomic Redis hold validation that checks token metadata, ownership, every held seat key and at least ten seconds of remaining TTL.
- [x] Added Flyway migration `V2__use_string_user_ids.sql`. It converts the booking and idempotency `user_id` columns from UUID to VARCHAR so they match the existing string-based hold API. Migration V1 remains unchanged.
- [x] Added a separate transactional booking writer. It creates a `PENDING` booking, inserts durable booking-seat claims and stores the idempotency response in the same PostgreSQL transaction.
- [x] Used `INSERT ... ON CONFLICT DO NOTHING` and `SELECT ... FOR UPDATE` to serialize concurrent requests with the same idempotency scope.
- [x] Kept Redis release outside the database transaction. Redis cleanup is attempted only after PostgreSQL commits; cleanup failure does not undo the durable seat claim.
- [x] Mapped PostgreSQL data-integrity conflicts to HTTP 409. The existing partial unique index on active booking-seat claims remains the final protection against duplicate bookings.
- [x] Added configurable per-seat amount in integer cents using `BOOKING_PRICE_PER_SEAT_CENTS`. The default of 1000 cents is a development placeholder and must be overridden for any real pricing scenario.
- [x] Added integration tests for successful confirmation and post-commit Redis cleanup, expired and wrong-token holds, wrong-owner holds, insufficient TTL, idempotent replay and request-hash conflict, a pre-existing `CONFIRMED` booking with an active seat claim, and ten concurrent database attempts after Redis state is cleared.
- [x] Added MVC coverage proving database constraint violations return a clean HTTP 409 `SEAT_UNAVAILABLE` response.
- [x] Updated the Booking Service OpenAPI contract, endpoint inventory, database schema notes and README.

**Verification:** Completed and locally verified. GitHub Actions Booking Service CI passed.
- [x] Ran `.\mvnw.cmd -Dtest=BookingConfirmationServiceIntegrationTest,BookingControllerWebMvcTest test`; targeted confirmation integration and controller tests passed.
- [x] Ran `.\mvnw.cmd clean verify` from `booking-service`; the complete Maven verification lifecycle passed with Docker/Testcontainers available.
- [x] Verified the ten-thread database race after Redis hold state was removed; exactly one booking and one active seat claim were created.
- [x] Verified the confirmation happy path creates a `PENDING` booking and releases the Redis hold after the database transaction commits.
- [x] Verified idempotent replay returns the original booking and a reused key with a different request is rejected.
- [x] Verified expired, unknown/wrong-token, wrong-owner and insufficient-TTL hold cases.
- [x] Verified an already-claimed seat cannot be booked again and database constraint conflicts map to HTTP 409 `SEAT_UNAVAILABLE`.
- [x] Verified the documented confirmation API flow locally.
- [x] Confirmed GitHub Actions Booking Service CI passed all 72 tests with zero failures and zero errors.

**Day 13 Outcome:** Completed and locally verified. Booking confirmation, transaction-safe persistence, post-commit Redis cleanup, idempotency, database-enforced seat uniqueness, conflict handling, automated tests and project documentation are implemented, tested and committed.

**Next:** Day 14 – Hold hardening, Week 2 review and retrospective.

---

### Day 14 – Hold Hardening and Week 2 Retrospective

**Completed:**
- [x] Added an MVC test proving a valid four-seat hold request returns all four requested seat IDs.
- [x] Added a service-layer test proving a five-seat request is rejected before any repository or Redis interaction.
- [x] Added a concurrent Redis integration test in which two users request overlapping four-seat holds at the same time. The test asserts exactly one complete hold succeeds, every winning seat key belongs to that hold, and the losing request leaves no partial seat keys or token metadata.
- [x] Added owner-checked `GET /bookings/{bookingId}` to return the latest persisted booking status and its seat IDs.
- [x] Added `BookingQueryService` and its implementation, a repository query for the booking's seat IDs, and an HTTP 403 `BOOKING_NOT_OWNED` error mapping.
- [x] Added MVC, service unit and database integration coverage for successful retrieval, owner validation, missing bookings and returned seat IDs.
- [x] Kept the hardening changes within the Booking Service. No database migration or Payment Service change was required; the existing four-seat validation and atomic Lua reservation remain in place.

**Verification:** Completed and locally verified. GitHub Actions Booking Service CI passed (run #13).
- [x] Ran the targeted hold controller and service tests.
- [x] Ran the booking retrieval controller, service and database integration tests.
- [x] Ran the Redis Testcontainers integration tests, including the concurrent overlapping-hold scenario.
- [x] Ran the complete Booking Service Maven `clean verify` lifecycle.
- [x] Confirmed GitHub Actions Booking Service CI passed (run #13) for the latest Day 14 implementation commit.
- [x] Created and pushed the annotated `v0.1` tag and verified that it points to the Week 2 release commit on `origin`.

**Day 14 Outcome:** Completed and locally verified. Hold hardening, concurrent reservation protection, owner-checked booking retrieval, automated tests and project documentation are implemented and verified. The annotated `v0.1` release tag has been created and pushed to `origin`.

**Next:** Day 15 – Idempotency Keys.

---

### Week 2 Retrospective

#### What went well
- Established an independent Java 21 / Spring Boot Booking Service with its own Maven build.
- Implemented PostgreSQL persistence, Flyway migrations, JPA entities and repositories.
- Delivered event creation, event listing and seat availability APIs with validation and consistent error handling.
- Implemented five-minute Redis holds, atomic multi-seat reservation, owner-checked release and stale-token protection.
- Implemented transactional booking confirmation, idempotency, durable database seat claims and post-commit Redis cleanup.
- Added owner-checked booking retrieval and automated concurrency tests.
- Established Booking Service GitHub Actions CI and completed the annotated `v0.1` release.

#### Challenges
- Keeping temporary Redis holds consistent with durable PostgreSQL booking-seat claims without a distributed transaction.
- Ensuring concurrent requests cannot create partial holds or duplicate durable seat claims.
- Preserving idempotent confirmation behaviour when the original Redis hold has already been released.
- Handling ownership checks consistently across hold release and booking retrieval.
- Keeping API contracts, database migrations, implementation, tests and documentation aligned.

#### Lessons learned
- Redis Lua scripts provide an atomic boundary for multi-key temporary holds.
- PostgreSQL constraints remain the final authority for durable seat ownership.
- A successful database commit must not be undone by a later Redis cleanup failure.
- Idempotent replay must be checked before validating a temporary hold that may no longer exist.
- Ownership validation must be enforced for operations that access user-specific bookings and holds.
- Concurrency tests should assert the complete resulting state, not only the number of successful responses.

#### Improvements for Week 3
- Implement the Payment Service as an independent service following the established architecture.
- Maintain separate Maven builds, databases and service responsibilities.
- Define and verify service API contracts before implementing integrations.
- Add automated tests for payment idempotency, timeouts and failure scenarios.
- Continue maintaining consistency between implementation, API documentation, tests and project progress.

#### Week 2 Outcome

Completed the Booking Service foundation, including event and seat APIs, atomic Redis holds, owner-checked hold release, transactional booking confirmation, idempotency, durable seat claims and owner-checked booking retrieval. Automated tests and Booking Service CI were verified, and the annotated `v0.1` release tag was created and pushed.

---

## Week 3 – Implementation

**Focus:** Complete the remaining Booking Service work and continue with Payment Service implementation according to the development schedule.

### Day 15 – Idempotency Keys

**Completed:**
- [x] Required the `Idempotency-Key` header on `POST /bookings/confirm`.
- [x] Scoped booking confirmation idempotency by `(userId, endpoint, idempotencyKey)`.
- [x] Persisted the request hash and original HTTP response status and body in PostgreSQL.
- [x] Returned the original stored response for the same idempotency key and identical request body, including after the Redis hold was released.
- [x] Rejected reuse of the same key with a different request body using HTTP 409 `IDEMPOTENCY_CONFLICT`.
- [x] Added automated coverage for duplicate requests, conflicting request bodies, missing idempotency headers and concurrent requests.
- [x] Ensured repeated or concurrent confirmation requests do not create duplicate bookings or active booking-seat claims.

**Verification:** Completed and locally verified.
- [x] Ran the targeted booking confirmation integration, booking API and controller tests; all passed.
- [x] Ran `.mvnw.cmd clean verify` from `booking-service`; the complete Maven verification lifecycle passed.
- [x] Verified a same-key/same-body retry returns the original HTTP 201 response and booking ID.
- [x] Verified reusing the same key with a different request body returns HTTP 409.
- [x] Verified concurrent requests with the same idempotency key return the same booking response, create exactly one booking and retain only one active booking-seat claim.
- [x] Verified an identical retry succeeds even after the original Redis hold has been released.
- [x] Verified a missing `Idempotency-Key` header is rejected with HTTP 400.

**Day 15 Outcome:** Completed and locally verified. Booking confirmation persists idempotency records, replays the original HTTP 201 response for identical retries, returns HTTP 409 for conflicting requests, and prevents duplicate bookings during concurrent retries.

**Next:** Day 16 – Payment Service initial setup.
