CREATE TABLE events
(
    id         UUID PRIMARY KEY,
    name       VARCHAR(255) NOT NULL,
    starts_at  TIMESTAMPTZ  NOT NULL,
    seat_count INTEGER      NOT NULL CHECK (seat_count > 0),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE seats
(
    id         UUID PRIMARY KEY,
    event_id   UUID        NOT NULL REFERENCES events (id),
    label      VARCHAR(50) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_seats_event_label UNIQUE (event_id, label),
    CONSTRAINT uq_seats_event_id UNIQUE (event_id, id)
);

CREATE TABLE bookings
(
    id           UUID PRIMARY KEY,
    event_id     UUID        NOT NULL REFERENCES events (id),
    user_id      UUID        NOT NULL,
    status       VARCHAR(20) NOT NULL
        CHECK (status IN ('PENDING', 'CONFIRMED', 'FAILED', 'EXPIRED')),
    amount_cents BIGINT      NOT NULL CHECK (amount_cents > 0),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_bookings_id_event UNIQUE (id, event_id)
);

CREATE TABLE booking_seats
(
    booking_id  UUID        NOT NULL,
    event_id    UUID        NOT NULL,
    seat_id     UUID        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    released_at TIMESTAMPTZ,

    CONSTRAINT pk_booking_seats PRIMARY KEY (booking_id, seat_id),

    CONSTRAINT fk_booking_seats_booking
        FOREIGN KEY (booking_id, event_id)
            REFERENCES bookings (id, event_id),

    CONSTRAINT fk_booking_seats_seat
        FOREIGN KEY (event_id, seat_id)
            REFERENCES seats (event_id, id)
);

CREATE UNIQUE INDEX uq_booking_seats_active_seat
    ON booking_seats (event_id, seat_id) WHERE released_at IS NULL;

CREATE TABLE idempotency_records
(
    user_id         UUID         NOT NULL,
    endpoint        VARCHAR(255) NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    request_hash    VARCHAR(128) NOT NULL,
    response_status INTEGER,
    response_body   JSONB,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_idempotency_records
        PRIMARY KEY (user_id, endpoint, idempotency_key)
);

CREATE TABLE outbox_events
(
    id           UUID PRIMARY KEY,
    aggregate_id UUID         NOT NULL,
    event_type   VARCHAR(100) NOT NULL,
    payload      JSONB        NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at TIMESTAMPTZ
);

CREATE INDEX idx_bookings_event_status
    ON bookings (event_id, status);

CREATE INDEX idx_bookings_status_updated
    ON bookings (status, updated_at);

CREATE INDEX idx_seats_event
    ON seats (event_id);

CREATE INDEX idx_outbox_unpublished
    ON outbox_events (created_at) WHERE published_at IS NULL;
