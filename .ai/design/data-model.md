# Data Model & ERD: EventPulse

## 1. Entity-Relationship Diagram

```mermaid
erDiagram
    USERS {
        uuid id PK
        varchar full_name
        varchar email UK
        varchar password_hash
        varchar role
        int failed_login_attempts
        timestamptz locked_until
        timestamptz created_at
        timestamptz updated_at
        bigint version
    }

    REFRESH_TOKENS {
        uuid id PK
        uuid user_id FK
        varchar token_hash UK
        timestamptz expires_at
        timestamptz revoked_at
        timestamptz created_at
    }

    EVENTS {
        uuid id PK
        varchar event_code
        varchar name
        text description
        varchar venue
        varchar category
        timestamptz event_date_time
        numeric ticket_price
        int seats_available
        int total_seats
        uuid created_by FK
        timestamptz deleted_at
        timestamptz created_at
        timestamptz updated_at
        bigint version
    }

    BOOKINGS {
        uuid id PK
        varchar booking_reference UK
        uuid user_id FK
        uuid event_id FK
        int tickets
        numeric unit_price
        numeric total_price
        varchar status
        timestamptz booked_at
        timestamptz cancelled_at
        timestamptz created_at
        timestamptz updated_at
        bigint version
    }

    USERS ||--o{ REFRESH_TOKENS : "owns (ON DELETE CASCADE)"
    USERS ||--o{ EVENTS : "creates (ON DELETE SET NULL)"
    USERS ||--o{ BOOKINGS : "places (ON DELETE RESTRICT)"
    EVENTS ||--o{ BOOKINGS : "receives (ON DELETE RESTRICT)"
```

---

## 2. Schema Definition & PostgreSQL Best Practices (`V1__init_schema.sql`)

### Table: `users`
- `id` `UUID PRIMARY KEY`
- `full_name` `VARCHAR(120) NOT NULL`
- `email` `VARCHAR(255) NOT NULL`
- `password_hash` `VARCHAR(255) NOT NULL`
- `role` `VARCHAR(20) NOT NULL CHECK (role IN ('USER', 'ADMIN'))`
- `failed_login_attempts` `INTEGER NOT NULL DEFAULT 0 CHECK (failed_login_attempts >= 0)`
- `locked_until` `TIMESTAMPTZ`
- `created_at` `TIMESTAMPTZ NOT NULL`
- `updated_at` `TIMESTAMPTZ NOT NULL`
- `version` `BIGINT NOT NULL DEFAULT 0`
- **Index**: `CREATE UNIQUE INDEX uq_users_email_lower ON users (LOWER(email));` (case-insensitive email uniqueness)

### Table: `refresh_tokens`
- `id` `UUID PRIMARY KEY`
- `user_id` `UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE`
- `token_hash` `VARCHAR(64) NOT NULL UNIQUE` (SHA-256 hex digest of raw opaque token)
- `expires_at` `TIMESTAMPTZ NOT NULL`
- `revoked_at` `TIMESTAMPTZ`
- `created_at` `TIMESTAMPTZ NOT NULL`
- **Index**: `CREATE INDEX idx_refresh_tokens_user_active ON refresh_tokens (user_id) WHERE revoked_at IS NULL;`

### Table: `events`
- `id` `UUID PRIMARY KEY`
- `event_code` `VARCHAR(40) NOT NULL`
- `name` `VARCHAR(180) NOT NULL`
- `description` `TEXT`
- `venue` `VARCHAR(180) NOT NULL`
- `category` `VARCHAR(30) NOT NULL CHECK (category IN ('CONCERT', 'CONFERENCE', 'SPORTS', 'THEATRE', 'WORKSHOP', 'FESTIVAL', 'OTHER'))`
- `event_date_time` `TIMESTAMPTZ NOT NULL`
- `ticket_price` `NUMERIC(12, 2) NOT NULL CHECK (ticket_price >= 0)`
- `seats_available` `INTEGER NOT NULL CHECK (seats_available >= 0)`
- `total_seats` `INTEGER NOT NULL CHECK (total_seats >= 0 AND total_seats >= seats_available)`
- `created_by` `UUID REFERENCES users(id) ON DELETE SET NULL`
- `deleted_at` `TIMESTAMPTZ`
- `created_at` `TIMESTAMPTZ NOT NULL`
- `updated_at` `TIMESTAMPTZ NOT NULL`
- `version` `BIGINT NOT NULL DEFAULT 0`
- **Indexes**:
  - `CREATE UNIQUE INDEX uq_events_active_code ON events (UPPER(event_code)) WHERE deleted_at IS NULL;` (Unique event code across non-deleted events)
  - `CREATE INDEX idx_events_upcoming ON events (event_date_time ASC) WHERE deleted_at IS NULL;`
  - `CREATE INDEX idx_events_category_date ON events (category, event_date_time ASC) WHERE deleted_at IS NULL;`
  - `CREATE INDEX idx_events_price_date ON events (ticket_price, event_date_time ASC) WHERE deleted_at IS NULL;`

### Table: `bookings`
- `id` `UUID PRIMARY KEY`
- `booking_reference` `VARCHAR(24) NOT NULL UNIQUE`
- `user_id` `UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT`
- `event_id` `UUID NOT NULL REFERENCES events(id) ON DELETE RESTRICT`
- `tickets` `INTEGER NOT NULL CHECK (tickets >= 1)`
- `unit_price` `NUMERIC(12, 2) NOT NULL CHECK (unit_price >= 0)`
- `total_price` `NUMERIC(12, 2) NOT NULL CHECK (total_price >= 0)`
- `status` `VARCHAR(20) NOT NULL CHECK (status IN ('CONFIRMED', 'CANCELLED'))`
- `booked_at` `TIMESTAMPTZ NOT NULL`
- `cancelled_at` `TIMESTAMPTZ`
- `created_at` `TIMESTAMPTZ NOT NULL`
- `updated_at` `TIMESTAMPTZ NOT NULL`
- `version` `BIGINT NOT NULL DEFAULT 0`
- **Indexes**:
  - `CREATE INDEX idx_bookings_user_booked_at ON bookings (user_id, booked_at DESC);`
  - `CREATE INDEX idx_bookings_event_status ON bookings (event_id, status);`

---

## 3. Domain Invariants Summary
1. `event_code` is trimmed and normalized to uppercase on write; duplicates across non-deleted events fail at service layer AND partial unique index.
2. `seats_available` is initialized to `total_seats` on creation; `add-seats` increments both `seats_available` and `total_seats` by `seats` (`>= 1`). When an admin edits `totalSeats` or `seatsAvailable` via `PUT /api/events/{id}`, `total_seats` stays `>= seats_available`.
3. `bookings.total_price` is strictly computed server-side (`event.ticketPrice.multiply(BigDecimal.valueOf(tickets))`) and never accepted from the client.
4. All JPA relationships (`Booking.user`, `Booking.event`, `Event.createdBy`, `RefreshToken.user`) use `fetch = FetchType.LAZY`, and read queries use `JOIN FETCH` or `@EntityGraph` to eliminate N+1 queries.
