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