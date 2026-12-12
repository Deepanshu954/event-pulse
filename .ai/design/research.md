# Research & Competitive Analysis: EventPulse

## 1. Domain & Competitor Landscape
1. **Eventbrite**
   - *Strengths*: Clean discovery grid, keyword + category + date + price filtering, clear sold-out / upcoming indicators, fast ticket quantity selector modal.
   - *Limitations*: Multi-step checkout friction for simple event bookings; overly cluttered organizer dashboards for small/mid-size events.
   - *Takeaway for EventPulse*: Keep event discovery and ticket booking to a single fast modal interaction with real-time total computation and explicit sold-out/started disabled states.
2. **BookMyShow**
   - *Strengths*: Strong category taxonomy (`Concert`, `Sports`, `Theatre`, `Conference`), crisp venue/date metadata, clear inventory urgency indicators ("Filling Fast" / low seat badges).
   - *Limitations*: Heavy client bundles and aggressive promotional popups hurting Core Web Vitals.
   - *Takeaway for EventPulse*: Surface subtle low-availability visual cues when remaining seats fall below 20% while maintaining fast bundle splitting and 95+ Lighthouse hygiene.
3. **Ticketmaster / SeatGeek**
   - *Strengths*: Concurrency-safe inventory allocation and transparent order ledgers with booking references and exact price snapshots.
   - *Limitations*: Complex distributed waiting rooms overkill for single-venue/general-admission catalogs.
   - *Takeaway for EventPulse*: Snapshot `unitPrice` and `totalPrice` at booking time, generate human-readable `bookingReference` codes, and enforce row-level pessimistic locking (`SELECT ... FOR UPDATE`) in PostgreSQL so concurrent requests never oversell.

## 2. Technical Best Practices Researched (Spring Boot 3.5 + PostgreSQL + React)
- **Concurrency Control**: Use Spring Data JPA `@Lock(LockModeType.PESSIMISTIC_WRITE)` paired with `@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000")` inside `@Transactional` methods for seat deduction/restoration, combined with `@Version` optimistic locking for metadata updates and a `PessimisticLockingFailureException` -> RFC 7807 `409 Conflict` handler.
- **Time-Based Invariants**: Inject `java.time.Clock` as a Spring bean (`Clock.systemUTC()`) so "upcoming events", "no past event bookings", and "cancel before event start" rules can be deterministically verified in fast unit tests using `Clock.fixed(...)`.
- **Integration Testing**: Use Spring Boot 3.5 Testcontainers (`@ServiceConnection` + `PostgreSQLContainer<>("postgres:16-alpine")`) instead of H2 so PostgreSQL partial unique indexes (`WHERE deleted_at IS NULL`), `TIMESTAMPTZ`, `CHECK` constraints, and `FOR UPDATE` row locks are verified against the exact production engine.
- **Error Handling**: Standardize all API errors via `@RestControllerAdvice extends ResponseEntityExceptionHandler` emitting RFC 7807 `ProblemDetail` (`application/problem+json`) with `traceId`, semantic error `type` URIs, and field-level validation arrays without leaking stack traces.
- **Frontend Stack**: React 19 + TypeScript + Vite 6 + Tailwind CSS v4 + TanStack Query v5 + Zustand + React Hook Form + Zod + Lucide React, using `React.lazy` route splitting and `manualChunks` for high Lighthouse scores.
