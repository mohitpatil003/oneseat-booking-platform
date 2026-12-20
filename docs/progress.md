# Progress Log

## Day 1

**Done:**
- Installed and configured development tools.
- Verified Docker setup.
- Created the GitHub repository.
- Connected Gemini with IntelliJ.

**Next:** Day 2 – Define personas, user stories, acceptance criteria, and MoSCoW scope.

---

## Day 2

**Done:**
- Created `docs/requirements.md`.
- Defined the problem statement and user personas.
- Documented 7 user stories with acceptance criteria.
- Established the initial MoSCoW scope.

**Next:** Day 3 – Define numeric NFR targets, assumptions, constraints, risks, and test and measurement plans.

---

## Day 3

**Done:**
- Defined numeric non-functional requirements and performance targets.
- Documented assumptions, constraints, and out-of-scope items.
- Identified the top 5 project risks.
- Created a test and measurement plan covering failure scenarios.

**Next:** Day 4 – Create the Mermaid architecture diagram, module boundaries, and domain model.

---

## Day 4

**Done:**
- Created the Mermaid system architecture diagram for three services.
- Defined service boundaries and responsibilities.
- Documented per-service package structures.
- Designed the domain model for Event, Seat, Hold, Booking, Payment, IdempotencyRecord, and OutboxEvent in `docs/architecture.md`.

**Next:** Day 5 – Design database schemas, constraints, indexes, and draft API endpoints.

---

## Day 5

**Done:**
- Designed database tables and ownership for `booking_db`, `payment_db`, and `notification_db`.
- Defined database constraints and indexes.
- Created the initial REST endpoint inventory in `docs/api/endpoints.md`.
- Documented service-level data ownership.

**Next:** Day 6 – Create OpenAPI specifications, Kafka event catalogue, sequence diagrams, and failure-mode documentation.

---

## Day 6

**Done:**
- Created OpenAPI specifications for Booking Service and Payment Service.
- Documented Kafka events, topics, keys, schemas, retries, and DLQ strategy.
- Created five sequence diagrams covering hold, confirmation, payment failure, hold expiry, and stale PENDING reconciliation.
- Documented failure scenarios involving Redis, PostgreSQL, Kafka, Payment Service, and Notification Service.

**Next:** Day 7 – Create Architecture Decision Records, review MVP scope, and complete the Week 1 retrospective.

---

## Day 7

**Done:**
- Created five Architecture Decision Records covering:
    - Redis holds and database constraints.
    - Service boundaries and data ownership.
    - Transactional outbox.
    - Idempotency strategy.
    - REST communication and circuit breaker.
- Reviewed and refined MVP scope using MoSCoW.
- Completed the Week 1 retrospective.
- Committed requirements and architecture decisions.

**Next:** Day 8 – Create the standalone Booking Service Spring Boot project and establish its foundation.

---

## Day 8 – Booking Service Initial Setup

**Done:**
- Created an independent Booking Service Maven project using Java 21 and Spring Boot 4.2.1.
- Configured the initial project dependencies and Maven Wrapper.
- Established the base package structure and Spring Boot application entry point.
- Configured application properties for PostgreSQL, Redis, Kafka, Flyway and Actuator.
- Added the initial Flyway migration placeholder.
- Added the application context test.
- Prepared Docker Compose infrastructure for PostgreSQL, Redis and Kafka.
- Updated README with Booking Service setup and execution instructions.
- Verified Maven dependency resolution, application startup and local infrastructure.

**Next:** Day 9 – Implement the Booking Service database schema, domain entities, repositories and persistence tests.

---

## Day 9 – Booking Persistence and Integration Testing

**Done:**
- Implemented the initial PostgreSQL schema using Flyway migration `V1__initial_schema.sql`.
- Created JPA entities for Event, Seat, Booking, BookingSeat, IdempotencyRecord and OutboxEvent.
- Implemented Spring Data JPA repositories.
- Configured Hibernate schema validation using `ddl-auto: validate`.
- Configured PostgreSQL, Redis and Kafka Testcontainers in the booking-service integration test base.
- Configured dynamic Spring properties to connect the application to the Testcontainers instances.
- Implemented `InfrastructureIntegrationTest` to verify PostgreSQL, Redis and Kafka connectivity.
- Implemented `EventRepositoryIntegrationTest` to verify event persistence and retrieval using PostgreSQL.
- Kept integration-test infrastructure isolated within the booking-service test setup.

**Verification completed:**
- [x] PostgreSQL connectivity test passed.
- [x] Redis connectivity test passed.
- [x] Kafka connectivity test passed.
- [x] Event repository integration test passed.
- [x] Complete booking-service test suite passed using Maven `clean verify`.

**Outcome:** Booking Service persistence and integration-test infrastructure configured and verified with PostgreSQL, Redis and Kafka Testcontainers.

**Next:** Day 10 – Continue implementing the next Booking Service functionality according to the project plan.

---

## Day 10 – Service Interface and Implementation Refactor

**Implemented and committed:**
- Converted `EventService` into a business service interface.
- Added `EventServiceImpl` under `service/impl/` and moved the existing event creation logic without changing its behavior.
- Converted `SeatAvailabilityService` into a business service interface.
- Added `SeatAvailabilityServiceImpl` under `service/impl/` and preserved the existing availability and Redis fail-closed logic.
- Kept `EventController` dependent on service interfaces.
- Updated service unit tests to instantiate the implementation classes.
- Updated architecture documentation, AI development rules, and README structure/status.
- Documented the same convention for future services without creating empty Payment or Notification service classes.

**Verification completed:**
- [x] Complete Booking Service test suite passes.
- [x] Maven `clean verify` passes.
- [x] Spring application context starts with the new implementation beans.

**Outcome:** Booking Service service-layer refactoring and documentation completed. All local Maven verification checks passed.

**Next:** Day 11 – Continue Booking Service implementation according to the project plan.

---

# Week 1 Retrospective

### What went well
- Defined the project problem, personas, and user stories with acceptance criteria.
- Established measurable non-functional requirements and performance targets.
- Designed the three-service architecture and service ownership.
- Designed database schemas, constraints, and indexes for all three services.
- Defined REST API contracts and Kafka event structures.
- Documented failure scenarios and recovery behaviour.
- Created five Architecture Decision Records.

### Challenges
- Maintaining consistency between temporary Redis holds and durable PostgreSQL seat claims.
- Handling ambiguous payment outcomes when requests time out.
- Managing service boundaries and data ownership in a microservices architecture.
- Keeping the MVP scope realistic within the available development time.

### Lessons learned
- Database constraints must enforce seat ownership as the final safety mechanism.
- Idempotency is essential for safe retries.
- A payment timeout does not necessarily mean payment failure.
- Transactional outbox prevents losing booking confirmation events.
- Each service must own its data and database.

### Improvements for Week 2
- Implement Booking Service before starting the other services.
- Build one feature at a time.
- Write tests for important business rules and failure scenarios.
- Verify database constraints and API contracts during implementation.
- Avoid adding features outside the agreed MVP scope.

### Week 1 Outcome

Completed the initial requirements and architecture design, documented five architecture decisions, reviewed the MVP scope, and established the initial Booking Service project foundation.

---

# Week 2 – Implementation

**Focus:** Implement the Booking Service incrementally, starting with database design, domain entities, repositories, and tested booking workflows.