# OneSeat - API Endpoint List

## Scope

This is the Day 5 endpoint inventory. It records the planned REST endpoints and their purpose. Detailed OpenAPI definitions, request/response schemas, validation rules and error examples are part of Day 6.

## Common headers

- `X-Correlation-Id`: carried on every request and every inter-service call.
- `Idempotency-Key`: required on booking confirmation. Clients must reuse the same key and identical request body when retrying the same operation. The idempotency scope is `(userId, endpoint, idempotencyKey)`; a replay returns the original booking response. Payment-service will use the booking ID as its charge idempotency key when integrated.
- `userId`: supplied with hold and booking operations as a development caller identifier. It is not authenticated. A caller can spoof this header, so the current ownership checks are not production-grade authorization; JWT or equivalent authentication is still required.

## booking-service - Port 8081

| Method   | Endpoint                  | Purpose                                                                                            |
|----------|---------------------------|----------------------------------------------------------------------------------------------------|
| `POST`   | `/events`                 | Create an event and generate its seats.                                                            |
| `GET`    | `/events`                 | List all events; returns an empty array when no events exist.                                      |
| `GET`    | `/events/{eventId}/seats` | Return seat availability as `AVAILABLE`, `HELD` or `SOLD`.                                         |
| `POST`   | `/events/{eventId}/holds` | Hold one to four seats for five minutes; the operation is all-or-nothing and returns a hold token. |
| `DELETE` | `/holds/{holdToken}`      | Release a hold immediately after verifying its owner.                                              |
| `POST`   | `/bookings/confirm`       | Create a PENDING booking and durable seat claims from a valid hold. Reuse the same `Idempotency-Key` and body for retries; payment is not called in the current Booking Service implementation. |
| `GET`    | `/bookings/{bookingId}`   | Retrieve latest persisted status and seat IDs; compares the supplied development `userId` header with the owner (403 on mismatch, 404 when absent). |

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
- Request/response fields, HTTP error codes and OpenAPI files are defined on Day 6.
