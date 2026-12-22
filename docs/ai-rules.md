# AI rules for OneSeat

Stack: Java 21, Spring Boot 4.2.1, Maven, PostgreSQL, Redis, Kafka, Flyway.

- Constructor injection only; DTOs at API boundaries; no business logic in controllers.
- Every Kafka consumer is idempotent.
- Every new class gets JUnit 5 tests; use Testcontainers for integration tests.
- Never hardcode secrets; read them from environment variables.
- Write the failing test first, then the minimal code. Do not touch unrelated files.
- Read docs/requirements.md before implementing a story. One change per user story or task.

## API Contract Rules

- Treat `docs/api/endpoints.md` as the authoritative REST endpoint inventory.
- Treat each service-specific OpenAPI YAML file as the source of truth for its API contract.
- Before implementing an endpoint, read its complete OpenAPI operation, including parameters, headers, request schemas, response schemas and documented error responses.
- Do not invent endpoints, request fields, response fields, validation constraints or HTTP status codes.
- Keep controller mappings, DTOs, validation annotations, response codes and error bodies consistent with the existing contract.
- If an API contract must change, explain the reason and proposed change first. Obtain explicit approval before modifying the endpoint inventory or OpenAPI specification.
- Add tests that verify implementation against the documented contract.

- booking_db (Postgres) is the source of truth for sold seats. Redis holds only temporary seat holds.
- Booking confirmation idempotency is scoped by (user_id, endpoint, idempotency_key). The same scope and request body must return the original stored HTTP response. Reusing the same scope with a different request body must return HTTP 409 Conflict.
- Idempotent replays must return the original stored response even if the booking state has subsequently changed. Use GET /bookings/{bookingId} to retrieve the latest booking status.
- Payment-service uses bookingId as its payment idempotency key. Repeated requests with the same booking ID return the existing payment operation and must never initiate a second charge.
- Payment-service persists PROCESSING before invoking the simulated payment provider.
- PROCESSING and TIMED_OUT are unresolved, non-final payment states. An ambiguous timeout must not be treated as definitive payment failure.
- Booking-service retains active booking-seat claims until payment reconciliation establishes SUCCEEDED or definitive FAILED.
- Package roots: com.oneseat.booking, com.oneseat.payment, com.oneseat.notification.
- Each service is a standalone Maven project with its own pom.xml and mvnw; no parent pom, no shared library.
- Each service owns its database; never read tables of another service or import its classes.
- Services talk only through REST and Kafka; pass a correlation id header on every call.
- Layers per service: controller, service (business interfaces), service/impl (business implementations), dto, entity, mapper, repository, exception, config, common (plus redis, client, messaging, provider, mail where needed).
- Controllers handle HTTP only. Services hold business logic and transactions and return DTOs, never entities. Repositories contain queries only.
- Dependencies point one way: controller to service to repository, client, redis or messaging. Entities import no other layer.
- Naming: XxxController, XxxService, XxxRepository, XxxRequest, XxxResponse, XxxMapper, XxxException.
- Test layout mirrors main packages: WebMvcTest for controllers, Mockito unit tests for services, Testcontainers for repositories and integration tests.

## Service Layer Rules

- Every implemented business service must have an interface and a separate implementation.
- Service interfaces must be placed in the service package.
- Service implementations must be placed in service/impl.
- Implementation classes must follow the XxxServiceImpl naming convention.
- Controllers must depend on service interfaces, not implementation classes.
- Business logic and transaction boundaries belong in service implementations.
- Use constructor injection only.
- Controller unit tests must mock service interfaces.
- Service implementation tests must use Mockito for repository and external dependency mocks.
- Do not create empty service interfaces or implementations without an actual business responsibility.
- Keep service interfaces focused on business operations.
- Do not introduce shared service classes or dependencies across microservices.

## Integration Testing Rules

- Use JUnit 5 for unit and integration tests.
- Use Mockito for isolated service-layer unit tests.
- Use Testcontainers when integration tests require real infrastructure.
- The shared Booking Service `AbstractIntegrationTest` must start PostgreSQL only.
- Do not start Redis or Kafka in the shared PostgreSQL integration-test base unless a test explicitly requires those dependencies.
- Create dedicated test infrastructure for Redis-specific and Kafka-specific integration tests.
- Keep Testcontainers lifecycle compatible with Spring's cached application contexts. Do not allow a container to stop while a cached Spring context still depends on it.
- Register dynamic container connection properties through `@DynamicPropertySource`.
- Never hardcode dynamically mapped Testcontainers ports.
- Do not mark a test or implementation task complete until the relevant Maven test command passes.
- Do not change application architecture or remove application dependencies merely to work around an integration-test infrastructure issue.

## Documentation Formatting Rules

- Use exactly one H1 heading per Markdown document. Use H2 for main sections and H3 for subsections.
- Leave one blank line between headings, paragraphs, lists, tables and fenced code blocks. Remove trailing whitespace and avoid repeated blank lines.
- Use unordered lists for related items and numbered lists only for ordered procedures.
- Use task checkboxes for progress and verification status. Mark an item complete only when the stated work has been verified.
- Keep Markdown tables consistent, with a header row and separator row.
- Specify a language for fenced code blocks. Use fenced `mermaid` blocks for diagrams.
- Do not use HTML page-break tags or other HTML solely for document layout.
- Keep the README concise; use `docs/progress.md` as the detailed source of truth for day-by-day progress.
- Distinguish clearly between planned, implemented, locally verified and CI-verified work. Do not describe implementation as verified unless the relevant checks have passed.
