# OneSeat - API Endpoint List

## Scope

This inventory records the current Booking Service API surface and its implemented HTTP response codes, together with planned Payment and Notification Service endpoints. The Booking Service OpenAPI specification is authoritative for Booking Service request/response schemas and detailed response definitions.

## Common headers

- `X-Correlation-Id`: optional on inbound requests; when omitted or blank, Booking Service generates a UUID. A malformed UUID or duplicate header returns HTTP 400 with `INVALID_CORRELATION_ID`. The response includes the effective ID in the `X-Correlation-Id` header and error body.
- `Idempotency-Key`: required on booking confirmation. Clients must reuse the same key and identical request body when retrying the same operation. The idempotency scope is `(userId, endpoint, idempotencyKey)`. An identical retry returns the original stored HTTP 201 response and body, including after the Redis hold has been released; reusing the same key with a different request body returns HTTP 409. Payment-service will use the booking ID as its charge idempotency key when integrated.
- `userId`: supplied with hold and booking operations as a development caller identifier. It is not authenticated. A caller can spoof this header, so the current ownership checks are not production-grade authorization; JWT or equivalent authentication is still required.

## booking-service - Port 8081

| Method   | Endpoint                  | Purpose | HTTP responses |
|----------|---------------------------|---------|----------------|
| `POST`   | `/events`                 | Create an event and generate its seats. | `201`, `400`, `500`, `503` |
| `GET`    | `/events`                 | List all events; returns an empty array when no events exist. | `200`, `400`, `500`, `503` |
| `GET`    | `/events/{eventId}/seats` | Return seat availability as `AVAILABLE`, `HELD` or `SOLD`. | `200`, `400`, `404`, `500`, `503` |
| `POST`   | `/events/{eventId}/holds` | Hold one to four seats for five minutes; the operation is all-or-nothing and returns a hold token. | `201`, `400`, `404`, `409`, `500`, `503` |
| `DELETE` | `/holds/{holdToken}`      | Release a hold immediately after verifying its owner. | `204`, `400`, `403`, `404`, `500`, `503` |
| `POST`   | `/bookings/confirm`       | Create a PENDING booking from a valid hold; payment is not called yet. Same-key/same-body retries return the original stored HTTP 201 response; changed bodies with the same key return HTTP 409. | `201`, `400`, `403`, `404`, `409`, `500`, `503` |
| `GET`    | `/bookings/{bookingId}`   | Retrieve latest persisted status and seat IDs; caller must match the development `userId` owner. | `200`, `400`, `403`, `404`, `500`, `503` |

## Booking Service operational endpoints

| Method | Endpoint | Purpose | HTTP responses |
|---|---|---|---|
| `GET` | `/actuator/health` | Return the aggregate service health status. | `200`, `400`, `503` |
| `GET` | `/actuator/health/liveness` | Return the application liveness probe status. | `200`, `400`, `503` |
| `GET` | `/actuator/health/readiness` | Return the application readiness probe status. | `200`, `400`, `503` |
| `GET` | `/actuator/info` | Return exposed application information; may be an empty object. | `200`, `400` |

The aggregate health endpoint returns HTTP 200 for `UP` or `UNKNOWN`, and HTTP 503 for `DOWN` or `OUT_OF_SERVICE`. The liveness and readiness probe groups are enabled by `management.endpoint.health.probes.enabled: true`. Health details are hidden by the current Actuator configuration.

## Booking Service error response codes

Errors returned by Booking Service business endpoints use the JSON shape `{ "code": "...", "message": "...", "correlationId": "..." }` and include the effective `X-Correlation-Id` response header. The correlation filter's `INVALID_CORRELATION_ID` response uses the same shape. Actuator health responses use `HealthResponse` with a `status` field, not the common `ErrorResponse` schema.

| HTTP status | Application error code | Meaning |
|---|---|---|
| `400` | `BAD_REQUEST` | Invalid request body, failed validation, missing required header, or malformed UUID path parameter. |
| `400` | `INVALID_CORRELATION_ID` | Correlation ID is malformed or supplied more than once. |
| `403` | `HOLD_NOT_OWNED` | Caller does not own the hold being released or confirmed. |
| `403` | `BOOKING_NOT_OWNED` | Caller does not own the requested booking. |
| `404` | `RESOURCE_NOT_FOUND` | Requested event, seat, hold, or booking does not exist or the hold has expired. |
| `409` | `SEAT_UNAVAILABLE` | Requested seat is already held or has an active booking claim, or the hold has insufficient remaining time for confirmation. |
| `409` | `IDEMPOTENCY_CONFLICT` | An idempotency key was reused with a different request body. |
| `500` | `INTERNAL_ERROR` | Unexpected application error. |
| `503` | `DEPENDENCY_UNAVAILABLE` | A required database or Redis dependency is temporarily unavailable. |

The correlation filter can reject invalid or duplicate `X-Correlation-Id` headers before controller dispatch. These responses use `INVALID_CORRELATION_ID` rather than `BAD_REQUEST`.

## payment-service - Port 8082

| Method | Endpoint               | Purpose                                                                         |
|--------|------------------------|---------------------------------------------------------------------------------|
| `POST` | `/charges`             | Create or return the stored charge result. `Idempotency-Key` is the booking ID. |
| `GET`  | `/charges/{bookingId}` | Return the stored payment result for booking reconciliation.                    |

## notification-service - Port 8083

| Method | Endpoint           | Purpose                                                                                                      |
|--------|--------------------|--------------------------------------------------------------------------------------------------------------|
| `GET`  | `/actuator/health` | Report service health. Notification delivery is performed by the Kafka consumer, not a public REST endpoint. |

## Notes

- Booking-service is the public booking API. Payment-service integration is planned; Day 13 confirmation creates a PENDING booking and does not call payment-service.
- Notification-service consumes `booking.confirmed` from Kafka; it does not expose a notification-creation endpoint.
- Detailed request/response fields and reusable response schemas are defined in [`booking-service.yaml`](booking-service.yaml). The endpoint table above summarizes every response code currently implemented by the Booking Service.
