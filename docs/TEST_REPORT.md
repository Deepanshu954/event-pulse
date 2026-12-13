# Test Report — EventPulse

**Verification Date:** 2026-12-13  
**Environments Verified:** Java 21 bytecode (`--release 21`) on OpenJDK 27, Spring Boot 3.5.16, PostgreSQL 16 (Testcontainers & Docker Compose), Neon Serverless PostgreSQL + Vercel Services (`https://event-pulse-rose.vercel.app`), React 19 + TypeScript 7 + Vitest 5.1.2 + MSW 3.

---

## 1. Execution Summary

| Suite | Command | Total | Passed | Failed | Skipped | Coverage |
|---|---|---:|---:|---:|---:|---|
| **Backend Unit & Slice (`@WebMvcTest` / Mockito / JUnit 5)** | `./mvnw verify` | 56 | 56 | 0 | 0 | **88.1%** lines (847/961), 59.4% branches |
| **Backend Integration (`@Testcontainers` PostgreSQL 16)** | `./mvnw verify` | 9 | 9 | 0 | 0 | **66.3%** lines (637/961) |
| **Frontend Component & MSW Integration (Vitest + RTL)** | `npm run test:coverage` | 16 | 16 | 0 | 0 | **82.67%** lines, 80.83% stmts, 73.67% branches |
| **Live Production & Docker API + Playwright E2E** | `verify_live_e2e.mjs` against `event-pulse-rose.vercel.app` & Compose | Full flow | Passed | 0 | 0 | 0 browser console/page/5xx errors |

---

## 2. Backend Test Inventory

### Unit & Controller Slice Suites (`./mvnw verify` — 56 tests, enforced `>= 80%` JaCoCo line threshold)
- `DatabaseUrlEnvironmentPostProcessorTest` (3): Cloud `DATABASE_URL` / `DATABASE_URL_UNPOOLED` to JDBC/Flyway normalization (even with Neon `POSTGRES_HOST` present), explicit `SPRING_DATASOURCE_URL` opt-out, invalid scheme guard.
- `GlobalExceptionHandlerTest` (7): RFC 7807 `ProblemDetail` mapping (`404`, `409`, `403`, `400` validation field map with `traceId`, `405` Spring MVC error enrichment via `createResponseEntity`, `409` lock conflict, sanitized `500` with `traceId`).
- `TraceIdFilterTest` (2): MDC trace ID generation, header propagation, and cleanup.
- `DemoDataInitializerTest` (2): Idempotent demo user & event seeding.
- `UserTest` (1): Failed login counter, 5-attempt lockout window, and success reset.
- `JwtServiceTest` (4): HS256 token generation, expiration rejection via `Clock`, tamper rejection, and `prod` profile placeholder secret guard.
- `JwtAuthenticationFilterTest` (1): Bearer JWT context hydration and malformed token ignoring.
- `AuthRateLimitFilterTest` (1): `429 Too Many Requests` + `Retry-After` enforcement resistant to `X-Forwarded-For` spoofing.
- `AuthServiceTest` (5): Duplicate email conflict (`409`), forced `USER` role, uniform login failures, lockout, refresh token rotation + reuse theft protection, and Micrometer auth security counters.
- `AuthControllerTest` (6): `/api/auth/register` `201` + `HttpOnly; SameSite=Strict` cookie, validation `400`, `401`, `423`, `/refresh`, `/logout`, `/me`.
- `EventTest` (2): Code normalization, seat reservation/release/add invariants, `Math.addExact` overflow rejection, oversell rejection.
- `EventServiceTest` (6): Unique `eventCode` enforcement, past-date rejection, `PESSIMISTIC_WRITE` seat expansion, soft delete, search range validation, update invariants.
- `FlexibleDateTimeParserTest` (2): ISO-8601 date-time parsing, date-only `YYYY-MM-DD` start/end-of-day UTC normalization, malformed date rejection.
- `EventControllerTest` (4): Admin RBAC (`401`/`403`/`201`/`200`/`204`), positive whole-number validation, upcoming listing & flexible date-only search endpoint tests.
- `BookingServiceTest` (7): Atomic booking with `unitPrice * tickets` snapshot, capacity check without inventory drift, past-event rejection, user isolation, owner-only cancellation, pre-start cancellation guard, double-cancellation rejection, and Micrometer booking counters (`confirmed`, `cancelled`, `rejected`).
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

## 3. Frontend Test Inventory (`npm run test:coverage` — 16 tests)
- `Primitives.test.tsx` (2): `Button` disabled/loading behavior and `Modal` Escape/close accessibility.
- `ErrorBoundary.test.tsx` (1): Crash recovery UI rendering.
- `apiClient.test.ts` (2): Concurrent 401 token refresh single-flight mutex + `ProblemDetail` error extraction.
- `AuthFlow.test.tsx` (4): Login Zod validation + API sign-in, `409` ProblemDetail error rendering, `AdminRoute` RBAC block, `GuestRoute` authenticated redirect.
- `EventsDashboardPage.test.tsx` (3): Upcoming cards, disabled button on sold-out & started events, debounced name search with filter reset, live category search, and ticket booking flow.
- `MyBookingsPage.test.tsx` (1): Conditional Cancel CTA visibility and cancellation modal workflow.
- `AdminDashboardPage.test.tsx` (1): Admin `+50` add-seats, create event, and delete event flows.
- `App.test.tsx` (2): Role-based Admin Console nav visibility and sign-out session clearing.

---

## 4. Static Security, Container & Live E2E Verification
- **Backend Verification (`./mvnw verify -B`):** `56/56` unit/slice tests + `9/9` PostgreSQL 16 Testcontainers ITs passing (`0` failures, `0` skips); JaCoCo `jacoco:check` (`>= 80%` line ratio) passed at **88.1%**.
- **Frontend Build & Static Checks (`npm run build && npm run lint && npm audit --omit=dev`):** `0` TypeScript errors, `0` `oxlint` warnings/errors across 52 files, `0` production dependency vulnerabilities.
- **Container Footprint & Runtime Checks:** `jlink`-optimized backend image **`248MB`**, unprivileged Nginx frontend image **`76.9MB`**, `read_only` backend filesystem, `cap_drop: [ALL]`, and `no-new-privileges` enabled across containers.
- **Live Production (`https://event-pulse-rose.vercel.app`) & Docker Stack Verification:** Verified security headers (`CSP`, `X-Frame-Options: DENY`, `nosniff`, `Referrer-Policy`, `Permissions-Policy`), REST auth/booking/cancellation invariants, `/actuator/prometheus` custom metrics, and full Chromium Playwright E2E walkthrough (`0` console errors, `0` uncaught page errors, `0` 5xx responses).
