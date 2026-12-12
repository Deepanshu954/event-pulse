# ADR-002: Modular Monolith & PostgreSQL Row-Level Pessimistic Locking

## Status
Accepted

## Context
Ticket booking (`POST /api/events/{id}/book`), seat expansion (`POST /api/events/{id}/add-seats`), and cancellation (`POST /api/bookings/{id}/cancel`) concurrently mutate `events.seats_available`. Under simultaneous bursts, naive read-modify-write logic causes overselling and lost updates.

## Decision
1. Architect the backend as a **Modular Monolith** with strict package-by-feature isolation (`auth`, `event`, `booking`, `common`) backed by a single PostgreSQL 16 ACID database.
2. Enforce row-level pessimistic write locks (`LockModeType.PESSIMISTIC_WRITE` -> `SELECT ... FOR UPDATE`) with a bounded `3000ms` lock timeout on `events` during seat mutations, complemented by `@Version` optimistic locking for metadata edits and PostgreSQL `CHECK (seats_available >= 0)` invariants.
3. Soft-delete events via `deleted_at` coupled with a partial unique index `uq_events_active_code ON events (UPPER(event_code)) WHERE deleted_at IS NULL`.

## Consequences
- **Positive**: Zero overselling or lost seat updates under concurrent load, zero distributed Saga/Kafka/Redis operational complexity, preserved foreign keys for historical `My Bookings` receipts.
- **Trade-off**: Single primary database handles locking; horizontal scaling beyond single-region PostgreSQL throughput would later justify Redis Lua holds or partitioned event inventory shards.
