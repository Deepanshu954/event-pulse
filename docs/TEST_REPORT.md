# Test Report — EventPulse

**Verification Date:** 2026-12-12  
**Environments Verified:** Java 21 bytecode (`--release 21`) on OpenJDK 27, Spring Boot 3.5.16, PostgreSQL 16 (Testcontainers & Docker Compose), React 19 + TypeScript 7 + Vitest 5.1.2 + MSW 3.

---

## 1. Execution Summary

| Suite | Command | Total | Passed | Failed | Skipped | Coverage |
|---|---|---:|---:|---:|---:|---|
| **Backend Unit & Slice (`@WebMvcTest` / Mockito / JUnit 5)** | `./mvnw test` | 49 | 49 | 0 | 0 | **86.6%** lines (746/861), 58.8% branches |
| **Backend Integration (`@Testcontainers` PostgreSQL 16)** | `./mvnw verify` | 9 | 9 | 0 | 0 | **69.1%** lines (595/861) |
| **Frontend Component & MSW Integration (Vitest + RTL)** | `npm run test:coverage` | 14 | 14 | 0 | 0 | **81.51%** lines (388/476), 79.19% stmts |
| **Playwright Live Docker E2E Verification** | `node .ai/scratch/e2e/verify_ui.mjs` | Full flow | Passed | 0 | 0 | 0 browser console errors |

---

## 2. Backend Test Inventory

### Unit & Controller Slice Suites (`./mvnw test` — 49 tests)
- `GlobalExceptionHandlerTest` (6): RFC 7807 `ProblemDetail` mapping (`404`, `409`, `403`, `400` validation field map, `409` lock conflict, sanitized `500` with `traceId`).
- `TraceIdFilterTest` (2): MDC trace ID generation, header propagation, and cleanup.
- `DemoDataInitializerTest` (2): Idempotent demo user & event seeding.
- `UserTest` (1): Failed login counter, 5-attempt lockout window, and success reset.
- `JwtServiceTest` (3): HS256 token generation, expiration rejection via `Clock`, and tamper rejection.
- `JwtAuthenticationFilterTest` (1): Bearer JWT context hydration and malformed token ignoring.
- `AuthRateLimitFilterTest` (1): `429 Too Many Requests` + `Retry-After` enforcement resistant to `X-Forwarded-For` spoofing.
- `AuthServiceTest` (5): Duplicate email conflict (`409`), forced `USER` role, uniform login failures, lockout, and refresh token rotation + reuse theft protection.
- `AuthControllerTest` (5): `/api/auth/register` `201` + `HttpOnly; SameSite=Strict` cookie, validation `400`, `401`, `423`, `/refresh`, `/logout`, `/me`.
- `EventTest` (2): Code normalization, seat reservation/release/add invariants, oversell rejection.
- `EventServiceTest` (6): Unique `eventCode` enforcement, past-date rejection, `PESSIMISTIC_WRITE` seat expansion, soft delete, search range validation, update invariants.
- `EventControllerTest` (4): Admin RBAC (`401`/`403`/`201`/`200`/`204`), positive whole-number validation, upcoming listing & search endpoint tests.
- `BookingServiceTest` (7): Atomic booking with `unitPrice * tickets` snapshot, capacity check without inventory drift, past-event rejection, user isolation, owner-only cancellation, pre-start cancellation guard, double-cancellation rejection.
- `BookingControllerTest` (3): `POST /api/events/{id}/book`, strict rejection of `0` and decimal `2.5` ticket counts (`400`), `GET /api/bookings/me`, `POST /api/bookings/{id}/cancel`.

### Real PostgreSQL 16 Testcontainers Suites (`./mvnw verify` — 9 integration tests)
- `FlywaySchemaMigrationIT` (3): Verifies `V1__init_schema.sql` tables, PostgreSQL partial unique index `uq_events_active_code` (`WHERE deleted_at IS NULL`), and `CHECK` constraints.
- `UserRepositoryIT` (1): Case-insensitive `LOWER(email)` lookup against functional index `uq_users_email_lower`.
- `EventSearchRepositoryIT` (2): Verifies upcoming-only filtering, soft-delete exclusion, and combined JPA Specifications (`name`, `venue`, `category`, `dateFrom`/`dateTo`, `minPrice`/`maxPrice`).
- `EventBookingConcurrencyIT` (2):
  - **Concurrent Oversell Guard**: 12 parallel threads race to book 1 ticket each on an event with 3 remaining seats (`CountDownLatch` synchronized start) -> **exact 3 `CONFIRMED` bookings, 9 `BusinessConflictException` rejections, `0` seats left, `0` unexpected errors**.
  - **Concurrent Double-Cancel Guard**: 10 parallel threads race to cancel the same 4-ticket booking -> **exact 1 cancellation succeeds, 9 fail cleanly, event seats restored once (`6 -> 10`)**.
- `EventPulseE2EJourneyIT` (1): Full HTTP round-trip via `TestRestTemplate` covering registration, admin RBAC, event creation, duplicate code `409`, search filters, booking, seat addition, cancellation, soft delete (`404` on event while preserving booking history).

---

## 3. Frontend Test Inventory (`npm run test:coverage` — 14 tests)
- `Primitives.test.tsx` (2): `Button` disabled/loading behavior and `Modal` Escape/close accessibility.
- `ErrorBoundary.test.tsx` (1): Crash recovery UI rendering.
- `apiClient.test.ts` (2): Concurrent 401 token refresh single-flight mutex + `ProblemDetail` error extraction.
- `AuthFlow.test.tsx` (3): Login Zod validation + API sign-in, `409` ProblemDetail error rendering, `AdminRoute` RBAC block.
- `EventsDashboardPage.test.tsx` (2): Upcoming cards, disabled button on sold-out events, live category search, and ticket booking flow.
- `MyBookingsPage.test.tsx` (1): Conditional Cancel CTA visibility and cancellation modal workflow.
- `AdminDashboardPage.test.tsx` (1): Admin `+50` add-seats, create event, and delete event flows.
- `App.test.tsx` (2): Role-based Admin Console nav visibility and sign-out session clearing.

---

## 4. Flakiness & Static Verification
- Executed 3 consecutive backend unit/slice runs (`./mvnw test && ./mvnw test && ./mvnw test`): **49/49 passing across all 3 runs**.
- Executed 3 consecutive frontend Vitest runs (`npm test && npm test && npm test`): **14/14 passing across all 3 runs**.
- `npm run build` (`tsc -b && vite build`): **0 TypeScript errors**; `oxlint`: **0 warnings, 0 errors**.
- `npm audit`: **0 vulnerabilities**.
