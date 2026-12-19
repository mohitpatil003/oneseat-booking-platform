# Progress log

## Day 1

Done: tools installed, Docker verified, repo created, Gemini connected in IntelliJ.
Next: Day 2 - personas, user stories with acceptance criteria, MoSCoW scope.

## Day 2

Done: docs/requirements.md with problem statement, personas, 7 user stories with acceptance criteria, and MoSCoW scope.
Next: Day 3 - numeric NFR targets, assumptions, constraints, risks, test and measurement plan.

## Day 3

Done: completed docs/requirements.md with numeric NFR targets, assumptions, constraints, out of scope, top 5 risks and a test and measurement plan with failure scenarios.
Next: Day 4 - Mermaid architecture diagram, module boundaries, domain model (Event, Seat, Hold, Booking, Payment, IdempotencyRecord, OutboxEvent).

## Day 4

Done: Mermaid system diagram for three services, service boundaries table, per-service package layout, and domain model by owning service in docs/architecture.md.
Next: Day 5 - database schema (booking_db, payment_db, notification_db), constraints, indexes, and a draft endpoint list.

## Day 5

Done: designed the tables, ownership, constraints and indexes for booking_db, payment_db and notification_db in docs/database-schema.md; drafted the REST endpoint inventory in docs/api/endpoints.md.
Next: Day 6 - OpenAPI specification per service, Kafka event catalog, sequence diagrams and failure-mode table.

## Day 6

Done: OpenAPI specifications for booking-service and payment-service, Kafka event catalogue with topic, key, schema, retries and DLQ, five sequence diagrams covering hold, confirm, payment failure, hold expiry and stale PENDING reconciliation, and failure-mode table for Redis, PostgreSQL, Kafka, payment-service and notification-service.
Next: Day 7 - five Architecture Decision Records (ADRs), scope review and Week 1 retrospective.

## Day 7

Done: Created five Architecture Decision Records (ADRs) covering Redis holds and database constraints, service boundaries and data ownership, transactional outbox, idempotency strategy, and REST communication with circuit breaker; reviewed and trimmed the MVP scope using MoSCoW; completed the Week 1 retrospective; committed requirements and architecture decisions.
Next: Day 8 - create the standalone booking-service Spring Boot project and begin implementation.

## Week 1 Retrospective

### What went well
- Defined the project problem, personas and user stories with acceptance criteria.
- Established measurable non-functional requirements and performance targets.
- Designed the three-service architecture and service ownership.
- Designed database schemas, constraints and indexes for all three services.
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
- Implement booking-service before starting the other services.
- Build one feature at a time.
- Write tests for important business rules and failure scenarios.
- Verify database constraints and API contracts during implementation.
- Avoid adding features outside the agreed MVP scope.

### Week 1 outcome
Completed the initial requirements and architecture design, documented five architecture decisions, reviewed the MVP scope, and prepared the project for implementation.
