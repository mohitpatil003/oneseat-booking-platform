# OneSeat - API Endpoint List

## Scope

This is the Day 5 endpoint inventory. It records the planned REST endpoints and their purpose. Detailed OpenAPI definitions, request/response schemas, validation rules and error examples are part of Day 6.

## Common headers

- `X-Correlation-Id`: carried on every request and every inter-service call.
- `Idempotency-Key`: required on booking confirmation. Payment-service uses the booking ID as the charge idempotency key.
- `userId`: supplied with hold and booking operations to identify the caller and verify ownership. It is a development identity header, not authentication; JWT authentication is out of scope.

## booking-service - Port 8081

| Method   | Endpoint                  | Purpose                                                                                            |
|----------|---------------------------|----------------------------------------------------------------------------------------------------|
| `POST`   | `/events`                 | Create an event and generate its seats.                                                            |
| `GET`    | `/events`                 | List all events; returns an empty array when no events exist.                                      |
| `GET`    | `/events/{eventId}/seats` | Return seat availability as `AVAILABLE`, `HELD` or `SOLD`.                                         |
| `POST`   | `/events/{eventId}/holds` | Hold one to four seats for five minutes; the operation is all-or-nothing and returns a hold token. |
| `DELETE` | `/holds/{holdToken}`      | Release a hold immediately after verifying its owner.                                              |
| `POST`   | `/bookings/confirm`       | Create a PENDING booking and durable seat claims from a valid hold. Requires `Idempotency-Key`; payment is not called in Day 13. |
| `GET`    | `/bookings/{bookingId}`   | Retrieve the latest persisted booking status and seat IDs; only the booking owner may access it (403 for another user, 404 when absent). |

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
