ALTER TABLE bookings
    ALTER COLUMN user_id TYPE VARCHAR(255)
    USING user_id::text;

ALTER TABLE idempotency_records
    ALTER COLUMN user_id TYPE VARCHAR(255)
    USING user_id::text;
