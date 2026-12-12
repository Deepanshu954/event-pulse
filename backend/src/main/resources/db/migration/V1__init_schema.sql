-- EventPulse V1 Schema (PostgreSQL 16+)
-- Strictly forward-only, enforcing database-level invariants alongside application rules.

CREATE TABLE users (
    id                    UUID PRIMARY KEY,
    full_name             VARCHAR(120) NOT NULL,
    email                 VARCHAR(255) NOT NULL,
    password_hash         VARCHAR(255) NOT NULL,
    role                  VARCHAR(20)  NOT NULL CHECK (role IN ('USER', 'ADMIN')),
    failed_login_attempts INTEGER      NOT NULL DEFAULT 0 CHECK (failed_login_attempts >= 0),
    locked_until          TIMESTAMPTZ,
    created_at            TIMESTAMPTZ  NOT NULL,
    updated_at            TIMESTAMPTZ  NOT NULL,
    version               BIGINT       NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX uq_users_email_lower
    ON users (LOWER(email));

CREATE TABLE refresh_tokens (
    id         UUID PRIMARY KEY,
    user_id    UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash VARCHAR(64)  NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ  NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ  NOT NULL
);

CREATE INDEX idx_refresh_tokens_user_active
    ON refresh_tokens (user_id)
    WHERE revoked_at IS NULL;

CREATE TABLE events (
    id              UUID PRIMARY KEY,
    event_code      VARCHAR(40)    NOT NULL,
    name            VARCHAR(180)   NOT NULL,
    description     TEXT,
    venue           VARCHAR(180)   NOT NULL,
    category        VARCHAR(30)    NOT NULL CHECK (category IN ('CONCERT', 'CONFERENCE', 'SPORTS', 'THEATRE', 'WORKSHOP', 'FESTIVAL', 'OTHER')),
    event_date_time TIMESTAMPTZ    NOT NULL,
    ticket_price    NUMERIC(12, 2) NOT NULL CHECK (ticket_price >= 0),
    seats_available INTEGER        NOT NULL CHECK (seats_available >= 0),
    total_seats     INTEGER        NOT NULL CHECK (total_seats >= 0 AND total_seats >= seats_available),
    created_by      UUID           REFERENCES users (id) ON DELETE SET NULL,
    deleted_at      TIMESTAMPTZ,
    created_at      TIMESTAMPTZ    NOT NULL,
    updated_at      TIMESTAMPTZ    NOT NULL,
    version         BIGINT         NOT NULL DEFAULT 0
);

-- Enforce case-insensitive uniqueness on active (non-soft-deleted) events
CREATE UNIQUE INDEX uq_events_active_code
    ON events (UPPER(event_code))
    WHERE deleted_at IS NULL;

CREATE INDEX idx_events_upcoming
    ON events (event_date_time ASC)
    WHERE deleted_at IS NULL;

CREATE INDEX idx_events_category_date
    ON events (category, event_date_time ASC)
    WHERE deleted_at IS NULL;

CREATE INDEX idx_events_price_date
    ON events (ticket_price, event_date_time ASC)
    WHERE deleted_at IS NULL;

CREATE TABLE bookings (
    id                UUID PRIMARY KEY,
    booking_reference VARCHAR(24)    NOT NULL UNIQUE,
    user_id           UUID           NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    event_id          UUID           NOT NULL REFERENCES events (id) ON DELETE RESTRICT,
    tickets           INTEGER        NOT NULL CHECK (tickets >= 1),
    unit_price        NUMERIC(12, 2) NOT NULL CHECK (unit_price >= 0),
    total_price       NUMERIC(12, 2) NOT NULL CHECK (total_price >= 0),
    status            VARCHAR(20)    NOT NULL CHECK (status IN ('CONFIRMED', 'CANCELLED')),
    booked_at         TIMESTAMPTZ    NOT NULL,
    cancelled_at      TIMESTAMPTZ,
    created_at        TIMESTAMPTZ    NOT NULL,
    updated_at        TIMESTAMPTZ    NOT NULL,
    version           BIGINT         NOT NULL DEFAULT 0
);

CREATE INDEX idx_bookings_user_booked_at
    ON bookings (user_id, booked_at DESC);

CREATE INDEX idx_bookings_event_status
    ON bookings (event_id, status);
