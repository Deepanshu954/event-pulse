# System Overview: EventPulse

## Vision
EventPulse delivers a high-reliability, transparent, and visually refined ticket booking experience built with **Extreme Programming (XP)** and **Software Craftsmanship** principles: test-first development, clean domain modeling, strong database invariants, and pragmatic architecture.

## Domain Boundaries
1. **Identity & Access (`auth` module)**:
   - User registration (defaults strictly to `USER` role) and authentication.
   - Stateless JWT access tokens (`15 min` TTL) + hashed `refresh_tokens` stored in DB and delivered via `httpOnly; SameSite=Strict` cookies.
   - Account lockout protection against brute-force logins and IP rate limiting.
2. **Event Inventory (`event` module)**:
   - Manages upcoming events (`id`, `eventCode`, `name`, `description`, `venue`, `category`, `eventDateTime`, `ticketPrice`, `seatsAvailable`, `totalSeats`).
   - Enforces case-insensitive uniqueness on `eventCode` across active events via application check + PostgreSQL partial unique index (`WHERE deleted_at IS NULL`).
   - Supports multi-criteria JPA Specifications search (name, venue, category, date range, price range) and soft deletion (`deleted_at`) so historical booking records remain intact.
3. **Ticketing & Ledger (`booking` module)**:
   - Serializes seat deductions and restorations on the `events` row using `LockModeType.PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE` with bounded `3000ms` lock timeout).
   - Snapshots `unitPrice` and computes `totalPrice = unitPrice * tickets` at booking time so later event price updates never corrupt historical receipts.
   - Enforces ownership and pre-start time windows on cancellations, preventing duplicate cancellations idempotently via state validation.

## Key User Journeys
- **Attendee Journey**: Register / Sign In -> Browse Upcoming Events -> Search & Filter -> Select Ticket Count & Confirm Booking -> View Receipt in My Bookings -> Cancel Eligible Booking (Seats Restored).
- **Admin Journey**: Sign In as Admin -> Open Admin Console -> Create New Event -> Edit Price/Details -> Add Additional Seats -> Soft-Delete Cancelled Event.
