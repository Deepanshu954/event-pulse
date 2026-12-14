# ADR-004: Database-Backed Booking Idempotency & Separated Inventory Editing

## Status
Accepted

## Context
Two distinct correctness risks existed in initial booking/event mutations:
1. Client retries or gateway timeouts on `POST /api/events/{id}/book` could execute two separate reservations and double-book seats, while random 6-character booking references had no collision guarantee.
2. Ordinary metadata editing (`PUT /api/events/{id}`) accepted a required `seatsAvailable` value and overwrote `Event.seatsAvailable`, allowing stale admin forms to clobber concurrent bookings and silently mutate `totalSeats` during cancellations.

## Decision
1. Add Flyway migration `V3__booking_idempotency_and_inventory_constraints.sql` creating `booking_reference_seq` (sequence-backed `BK-<YYYY>-<BASE36SEQ>-<RAND>` references) and `booking_idempotency_keys` (`UNIQUE (user_id, idempotency_key)`).
2. Lock `events` first (`PESSIMISTIC_WRITE`), verify any `Idempotency-Key` record inside that transaction, replay identical requests with `200 OK` + `X-Idempotency-Replayed: true`, and reject key reuse across differing `eventId` or `tickets` with `409 Conflict`.
3. Split `Event.updateDetails` into metadata-only `Event.updateMetadata` and explicitly guarded `Event.resetUnbookedCapacity` (permitted only when `totalSeats == seatsAvailable`, i.e., zero booked seats). `Event.releaseSeats` strictly enforces `seatsAvailable <= totalSeats`. Capacity expansion uses `POST /api/events/{id}/add-seats` exclusively.

## Consequences
- **Positive**: Safe network retries without duplicate reservations, strict unidirectional module dependency (`booking -> event` only), and zero risk of admin form edits overwriting live seat inventory.
- **Trade-off**: Idempotency keys accumulate in PostgreSQL over 24h windows (`idx_booking_idempotency_expires_at` supports periodic archival/purge).
