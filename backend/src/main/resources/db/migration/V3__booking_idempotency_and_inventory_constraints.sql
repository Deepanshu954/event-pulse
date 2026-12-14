-- Forward-only migration for collision-safe booking references and idempotent booking requests.

CREATE SEQUENCE IF NOT EXISTS booking_reference_seq
    START WITH 1000
    INCREMENT BY 1;

CREATE TABLE booking_idempotency_keys (
    id              UUID PRIMARY KEY,
    user_id         UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    idempotency_key VARCHAR(128) NOT NULL,
    event_id        UUID         NOT NULL REFERENCES events (id) ON DELETE CASCADE,
    tickets         INTEGER      NOT NULL CHECK (tickets >= 1),
    booking_id      UUID         NOT NULL REFERENCES bookings (id) ON DELETE RESTRICT,
    created_at      TIMESTAMPTZ  NOT NULL,
    expires_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_booking_idempotency_user_key UNIQUE (user_id, idempotency_key)
);

CREATE INDEX idx_booking_idempotency_expires_at
    ON booking_idempotency_keys (expires_at);
