# EventPulse — Principal Engineering Code Audit, Validation & Hardening Report

**Audit Date:** 2026-12-14  
**Repository Baseline Commit:** `5bfdce6` (`main`, `v1.0.0`)  
**Scope:** Complete recursive audit and validation across Java 21 / Spring Boot 3.5 backend, Flyway PostgreSQL 16 schema, React 19 / TypeScript 7 frontend, Nginx / Vercel routing, Docker Compose infrastructure, CI/CD, and documentation.  
**Working Tree Status:** Audited modifications remain cleanly staged/unstaged locally without altering Git history or committing/pushing (`git commit` / history rewrite withheld per audit constraints).

---

## 1. Executive Summary

EventPulse began with a sound core architecture—a Spring Boot modular monolith paired with PostgreSQL pessimistic row locks, Flyway migrations, React 19, and a working test harness (`65` baseline backend tests and `16` frontend tests). However, Principal-level source inspection uncovered **multiple critical correctness, security, concurrency, data-integrity, and operational flaws** that were either untested or masked by standalone mocks:

- **2 P0 Critical Defects (Data Integrity & Concurrency):**
  1. `Event.updateDetails` / `UpdateEventRequest` silently overwrote `seatsAvailable` during ordinary event edits, risking overselling under concurrent bookings and corrupting `totalSeats` on cancellation (`Event.java`, `EventService.java`).
  2. `RefreshTokenRepository.findWithUserByTokenHash` performed an unlocked `SELECT`, permitting parallel `/api/auth/refresh` requests with the same cookie to mint duplicate valid tokens instead of serializing cleanly (`RefreshTokenRepository.java`, `AuthService.java`).
- **8 P1 High-Severity Security, Reliability & Correctness Defects:**
  3. `server.forward-headers-strategy: framework` + Nginx `$proxy_add_x_forwarded_for` allowed external attackers to spoof `X-Forwarded-For` and bypass IP rate limiting (`application.yml:36`, `nginx.conf:34`).
  4. Missing Origin/Referer/`Sec-Fetch-Site` defense on cookie-authenticated endpoints (`POST /api/auth/refresh`, `POST /api/auth/logout`) when Spring Security CSRF was globally disabled (`SecurityConfig.java`).
  5. Weak `prod` JWT secret validation (allowed repeated characters like `"a".repeat(64)`) and unvalidated empty `POSTGRES_PASSWORD` / `app.seed.enabled=true` startup states in `prod` (`JwtService.java`, `application-prod.yml`).
  6. No database-backed booking idempotency for client retries (`POST /api/events/{id}/book`) and pure random 6-character booking references with no sequence guarantee (`BookingService.java`).
  7. Unescaped SQL `LIKE` wildcards (`%`, `_`, `\`) in event search specifications and sub-microsecond truncation at `23:59:59.999` UTC (`EventSpecifications.java`, `FlexibleDateTimeParser.java`, `eventsApi.ts`).
  8. Unbounded IP counter map on burst distinct IPs in `AuthRateLimitFilter.java` and startup auto-generated Spring Security password logging (`EventPulseApplication.java`, `SecurityConfig.java`).
  9. Hardcoded demo admin & attendee passwords in compiled production frontend bundle (`LoginPage.tsx:115-123`).
  10. Page-1-only client calculations labelled as complete aggregate totals on Admin and My Bookings dashboards alongside missing pagination (`AdminDashboardPage.tsx`, `MyBookingsPage.tsx`).
- **Multiple P2 Maintainability, Validation & DevOps Deficiencies:** `parseInt` and `z.coerce.number()` numeric input coercion bugs (`BookTicketsModal.tsx`, `AddSeatsModal.tsx`, `EventFormModal.tsx`), missing keyboard `Tab` focus trapping and focus restoration (`Modal.tsx`), exposed Docker host ports (`compose.yaml`), missing coverage thresholds (`vite.config.ts`), unused Vite starter files (`frontend/public/icons.svg`, `frontend/README.md`), unchecked generic test warning (`EventServiceTest.java`), and unlabelled external/historical manual test claims (`docs/TEST_REPORT.md`).

All identified P0, P1, and P2 defects listed above have been remediated cleanly in code, database migrations, infrastructure configs, and automated tests without weakening assertions or introducing unnecessary complexity.

---

## 2. Actual Architecture Overview

EventPulse is implemented as a **Modular Monolith** backed by a single PostgreSQL 16 ACID instance and fronted by an Nginx-proxied React 19 SPA:

```mermaid
flowchart TD
    Browser["React 19 + TypeScript SPA"] -->|"HTTP/HTTPS :3000 -> :8080"| Nginx["Unprivileged Nginx Proxy (read-only rootfs)"]
    Nginx -->|"/api/* (X-Forwarded-For = $remote_addr)"| App["Spring Boot 3.5 Modular Monolith (:8080, non-root, read-only rootfs)"]
    App -->|"HikariCP + Flyway V1..V3 + SELECT FOR UPDATE"| DB[("PostgreSQL 16")]
    App -->|"/actuator/health, /prometheus"| Obs["Spring Boot Actuator & Micrometer"]
```

- **Auth Module (`com.eventpulse.modules.auth`)**: JWT (`JwtService`, `JwtAuthenticationFilter`), cookie origin guard (`CookieOriginValidationFilter`), bounded fixed-window rate limiter (`AuthRateLimitFilter`), account lockout (`User`), hashed refresh rotation (`RefreshToken`, `RefreshTokenRepository`).
- **Event Module (`com.eventpulse.modules.event`)**: Admin event CRUD + seat expansion (`EventController`, `AdminEventController`, `EventService`, `Event`, `EventSpecifications`). Zero outbound dependencies on `booking`.
- **Booking Module (`com.eventpulse.modules.booking`)**: Atomic ticket booking with `Idempotency-Key` support (`BookingController`, `BookingService`, `Booking`, `BookingIdempotencyKey`), cancellation, and personal booking summaries.
- **Common Infrastructure (`com.eventpulse.common`)**: Base UUID entity lifecycle (`BaseEntity`), UTC clock injection (`ClockConfig`), cloud DB URL normalization (`DatabaseUrlEnvironmentPostProcessor`), `prod` fail-fast config validator (`ProductionConfigurationValidator`), RFC 7807 `ProblemDetail` mapping (`GlobalExceptionHandler`), and request MDC trace correlation (`TraceIdFilter`).

Updated architecture diagrams are committed locally in [`docs/ARCHITECTURE.md`](ARCHITECTURE.md).

---

## 3. HLD Evaluation

- **Architectural Boundaries & Dependency Direction:** Strictly acyclic DAG verified after removing a potential circular design: `booking -> event`, `booking -> auth`, and all three feature modules depend only on `common`. When preventing admins from overwriting active booked seats in `EventService.updateEvent`, inventory checks were encapsulated inside `Event.getBookedSeatsCount()` (`totalSeats - seatsAvailable`) rather than injecting `BookingRepository` into `EventService`, avoiding an `event <-> booking` cycle (`ADR-004`).
- **Deployment Topology:** Docker Compose (`compose.yaml` + `compose.prod.yaml`) and Vercel Services (`vercel.json`) cleanly route external traffic through TLS/reverse-proxy layers while keeping PostgreSQL and JVM containers non-root and read-only.
- **Scalability & Observability:** Appropriate for single-primary PostgreSQL monolith throughput. Custom Micrometer counters (`eventpulse.bookings.*`, `eventpulse.auth.*`), MDC `traceId`, and Actuator readiness/liveness probes are wired. **Single-instance limitation documented:** `AuthRateLimitFilter` stores counters in JVM `ConcurrentHashMap`; multi-replica horizontal scaling requires Redis/gateway rate limiting.

---

## 4. LLD Evaluation

- **Controllers (`AuthController`, `EventController`, `AdminEventController`, `BookingController`):** Thin HTTP adapters handling `@Valid` DTO binding, cookies (`ResponseCookie`), status codes, headers (`Idempotency-Key`, `X-Idempotency-Replayed`), and `@PreAuthorize("hasRole('ADMIN')")` delegates. Zero business rules or repository access in controllers.
- **Services (`AuthService`, `EventService`, `BookingService`):** Class-level `@Transactional(readOnly = true)` with explicit method-level read-write `@Transactional` boundaries (`rollbackFor = Exception.class`, or targeted `noRollbackFor = {BadCredentialsException.class, AccountLockedException.class}` in `AuthService` so failed login counters and token reuse revocations persist rather than rolling back!).
- **Domain Entities (`User`, `RefreshToken`, `Event`, `Booking`, `BookingIdempotencyKey`):** Post-audit entities own meaningful state invariants: `User.recordFailedLogin`, `RefreshToken.revoke`, `Event.updateMetadata`, `Event.resetUnbookedCapacity`, `Event.reserveSeats`, `Event.releaseSeats`, `Booking.cancel`.
- **Exception Handling (`GlobalExceptionHandler`):** Maps domain, lock (`PessimisticLockingFailureException`, `OptimisticLockingFailureException`), constraint (`DataIntegrityViolationException`), validation, and unexpected errors consistently into RFC 7807 `ProblemDetail` with `traceId` without leaking stack traces.

---

## 5. SOLID Evaluation

- **Single Responsibility (SRP):** Restored cleanly in `Event` / `EventService` (`updateMetadata` vs `resetUnbookedCapacity` / `addSeats`), extracted `CookieOriginValidationFilter` for cookie CSRF validation, `ProductionConfigurationValidator` for `prod` fail-fast validation, and `PaginationControls` on React UI.
- **Open/Closed (OCP):** JPA `Specification<Event>` and `BookTicketsResult`/`Idempotency-Key` compose new criteria and idempotent flows without altering core booking paths.
- **Liskov Substitution (LSP):** All domain exceptions subclass `RuntimeException` with consistent semantics; Hibernate entities avoid fragile equality overrides in proxies (`BaseEntity` uses UUID identity).
- **Interface Segregation (ISP):** Spring Data repositories expose targeted query projections (`findActiveByIdForUpdate`, `findWithUserAndEventByIdForUpdate`, summary queries) without bloated shared interfaces. No unnecessary marker service interfaces were invented.
- **Dependency Inversion (DIP):** Business time (`java.time.Clock`), password encoding, and metrics (`MeterRegistry`) are injected through constructors, making time-sensitive lockout, JWT expiration, and rate limiting deterministically testable.

---

## 6. OOP Evaluation

- Replaced anemic mutability in `Event.updateDetails` with strict domain encapsulation:
  - `Event.updateMetadata(...)` updates descriptive attributes only and cannot silently overwrite seat counts.
  - `Event.resetUnbookedCapacity(int)` enforces the invariant `getBookedSeatsCount() == 0` (`totalSeats - seatsAvailable == 0`).
  - `Event.releaseSeats(int)` now throws `BusinessConflictException` instead of silently inflating `totalSeats` when returned tickets would exceed capacity.
- State transitions (`Booking.cancel` -> `CONFIRMED` to `CANCELLED`, `RefreshToken.revoke`, `Event.markDeleted`) are atomic inside entities and guarded against invalid transitions.
- DTOs (`record` types across requests/responses) are immutable and separated cleanly from JPA entities via `EventMapper` and `BookingMapper`.

---

## 7. DRY / KISS / YAGNI Evaluation

- **DRY Refactors Performed:** Extracted `EventSpecifications.toContainsLikePattern` for wildcard escaping across `name` and `venue`; extracted frontend `PaginationControls` replacing duplicated pagination UI across dashboards; consolidated validation logic in `validateTicketInput`, `validateSeatsInput`, and `getSearchFilterValidationError`.
- **KISS / YAGNI Preserved:** Retained the modular monolith, `RestTemplate`/`MockMvc`/`Testcontainers`, and Spring Data JPA rather than introducing unnecessary service interfaces, event sourcing, CQRS, or distributed caches before horizontal scaling requires them.

---

## 8. Database Review

- **Schema & Migrations:** Audited `V1__init_schema.sql`, `V2__add_trgm_search_indexes.sql`, and created forward-only [`V3__booking_idempotency_and_inventory_constraints.sql`](../backend/src/main/resources/db/migration/V3__booking_idempotency_and_inventory_constraints.sql). Existing migrations `V1` and `V2` remain completely unmodified.
- **Invariants & Constraints:**
  - `events`: `CHECK (ticket_price >= 0)`, `CHECK (seats_available >= 0)`, `CHECK (total_seats >= 0 AND total_seats >= seats_available)`, and partial unique index `uq_events_active_code ON events (UPPER(event_code)) WHERE deleted_at IS NULL`.
  - `bookings`: `CHECK (tickets >= 1)`, `CHECK (status IN ('CONFIRMED', 'CANCELLED'))`, `UNIQUE (booking_reference)`, FK `ON DELETE RESTRICT` preserving financial/order history when events are soft-deleted.
  - `V3`: Added `booking_reference_seq` (`START WITH 1000`) and `booking_idempotency_keys` (`UNIQUE (user_id, idempotency_key)`, `CHECK (tickets >= 1)`, `idx_booking_idempotency_expires_at`).
- **Indexes & Query Behaviour:** Verified `pg_trgm` GIN indexes (`LOWER(name) gin_trgm_ops`, `LOWER(venue) gin_trgm_ops`) execute with `ESCAPE '\'` in `EventSearchRepositoryIT` against real PostgreSQL 16; `BookingRepository.findByUserIdWithEvent` uses `@EntityGraph(attributePaths = {"event"})` avoiding N+1 queries. Removed redundant `@Param("pageable")` on `EventRepository.findAllActive`.

---

## 9. Security Review

- **Authentication & Tokens:** `BCryptPasswordEncoder(12)`, 5-attempt lockout for 15 minutes (`User`), short-lived HS256 JWT (900s), SHA-256 opaque refresh tokens in `HttpOnly; SameSite=Strict; Path=/api/auth` cookies. Fail-closed `UserDetailsService` bean eliminates Spring's auto-generated startup password.
- **Cookie CSRF Defense:** Added `CookieOriginValidationFilter` rejecting cross-site `Sec-Fetch-Site`, untrusted `Origin`, and untrusted `Referer` headers with `403 ProblemDetail` on `/api/auth/refresh` and `/api/auth/logout`. Also added `Idempotency-Key` and `X-Idempotency-Replayed` to `SecurityConfig` CORS headers.
- **Proxy / Rate-Limit Trust Boundary:** Changed `server.forward-headers-strategy` from `framework` (vulnerable to untrusted client `X-Forwarded-For` spoofing) to `native` Tomcat `RemoteIpValve` restricted to private proxy CIDRs, changed Nginx `X-Forwarded-For` to `$remote_addr`, and capped `AuthRateLimitFilter`'s in-memory map at 10,000 tracked keys.
- **Secret Scan Findings (Working Tree & Git History):**
  - `git log --all` history scan (`AWS`, `GitHub`, Neon DB URIs, private keys, JWT strings): **Clean — no production credentials or secrets found in Git commits.**
  - [`prompts/antigravity-session-transcript.jsonl`](../prompts/antigravity-session-transcript.jsonl) lines **527** and **533** contain two short-lived dev JWTs (`eyJhbGciOi...`, lengths 164 and 184) generated during an earlier local dev smoke run using the local `dev` secret; zero values are reproduced in this report, and those transcripts should be scrubbed if the signing key is ever reused outside local ephemeral tests (in production, distinct random secrets are enforced at boot by `JwtService`).
- **Frontend Bundle Hygiene:** Removed hardcoded demo credentials (`AdminPass123!`, `AttendeePass123!`) from `LoginPage.tsx` default production build output via opt-in `VITE_ENABLE_DEMO_LOGIN === 'true'` and `VITE_DEMO_*` variables.

---

## 10. Concurrency Review

- **Strict Lock Acquisition Order (`Event` -> `Booking`/`Idempotency`):**
  - Booking (`bookTicketsIdempotent`): Acquires `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`, 3,000ms lock timeout) on `events(id)`, checks idempotency record inside the lock, deducts seats, and persists booking + idempotency key atomically.
  - Cancellation (`cancelBooking`): Locks `bookings(id)` (via `findWithUserAndEventByIdForUpdate`), validates owner/state, locks `events(id)`, marks cancelled, restores seats.
  - Refresh Rotation (`refresh`): Acquires `PESSIMISTIC_WRITE` lock on `refresh_tokens(token_hash)` via `RefreshTokenRepository.findWithUserByTokenHash`, serializing concurrent rotations so strictly 1 succeeds and duplicate callers trigger token reuse revocation (`AuthConcurrencyIT`).
- Verified concurrently against real PostgreSQL 16 (`EventBookingConcurrencyIT` + `AuthConcurrencyIT`): oversell storm (12 threads / 3 seats), double-cancel storm (10 threads), concurrent `Idempotency-Key` retry storm (10 threads), concurrent `addSeats` + `bookTickets` + metadata edit + cancel conservation, and 8-thread concurrent refresh rotation race.

---

## 11. API Contract Review

Audited REST controllers against [`openapi.yaml`](../openapi.yaml), [`docs/API.md`](API.md), and frontend TypeScript API clients (`eventsApi.ts`, `bookingsApi.ts`, `authApi.ts`):
- Synchronized optional `seatsAvailable` on `UpdateEventRequest` (metadata edit safe while bookings exist; returns `409 Conflict` on conflicting inventory replacement).
- Added `Idempotency-Key` request header & `200 OK` + `X-Idempotency-Replayed: true` replay contract on `POST /api/events/{id}/book`.
- Added `GET /api/admin/events/summary` (`AdminEventSummaryResponse`) and `GET /api/bookings/me/summary` (`BookingSummaryResponse`).
- Documented `403` Origin/CSRF responses on `/api/auth/refresh` and `/api/auth/logout`.
- Validated `openapi.yaml` syntax (`OpenAPI 3.1.0`, `15` paths, `16` schemas).

---

## 12. Frontend Review

- **Validation Correctness:** Eliminated `Number.parseInt` truncation in `BookTicketsModal.tsx` and `AddSeatsModal.tsx`, and eliminated Zod `z.coerce.number()` coercing empty price inputs to `0` in `EventFormModal.tsx`. Invalid values (`""`, `"0"`, `"-1"`, `"2.5"`, `"abc"`, oversized counts) stay visible verbatim for explicit validation rejection with `aria-invalid` and `role="alert"`. Edit modal keeps seats read-only and omits `seatsAvailable` from `PUT`.
- **Pagination & Aggregate Metrics:** Added `PaginationControls` on `EventsDashboardPage`, `AdminDashboardPage`, and `MyBookingsPage` (size 20 for admin/bookings), resetting `page` cleanly on filter/toggle changes, and backed dashboard summary KPI cards with server-wide aggregate endpoints instead of summing only page 0.
- **Date Filtering & Validation:** Updated `normalizeStartDateParam` / `normalizeEndDateParam` (`eventsApi.ts`) to normalize `<input type="date">` `YYYY-MM-DD` bounds using user local day start/end (`00:00:00.000`–`23:59:59.999`) converted to UTC ISO, and added client-side inverted date/price filter guard in `EventFilterBar.tsx` / `useEventsQuery.ts`.
- **Accessibility & Cleanup:** Upgraded `Modal.tsx` with `Tab`/`Shift+Tab` keyboard focus trapping, initial focus placement, background scroll lock, and trigger focus restoration on close; removed unused starter files (`frontend/public/icons.svg`, `frontend/README.md`).

---

## 13. DevOps Review

- **Containers:** Backend uses custom `jlink` JRE on Alpine (`249MB`, `USER spring:spring`); frontend uses `nginxinc/nginx-unprivileged:1.27-alpine` (`76.9MB`, `USER nginx`). Both containers run cleanly with `read_only: true` root filesystems (`tmpfs` mounts for `/tmp` and `/var/cache/nginx`), `cap_drop: [ALL]`, `no-new-privileges:true`, `pids_limit`, and `mem_limit`.
- **Compose Exposure:** `compose.yaml` binds PostgreSQL (`5432`) and backend (`8080`) strictly to `127.0.0.1` with explicit `start_period: 30s` on backend readiness; [`compose.prod.yaml`](../compose.prod.yaml) removes host port bindings from Postgres and backend completely, requires `POSTGRES_PASSWORD`, `JWT_SECRET`, and `CORS_ALLOWED_ORIGINS` without defaults, and forces `SPRING_PROFILES_ACTIVE=prod`, `COOKIE_SECURE=true`, `APP_SEED_ENABLED=false`, and `SWAGGER_UI_ENABLED=false`.
- **CI Pipeline ([`.github/workflows/ci.yml`](../.github/workflows/ci.yml)):** Runs `./mvnw verify -B` (unit + Testcontainers + JaCoCo >= 80%), frontend `build`, `lint`, `test:coverage` (enforcing 80%/80%/80%/70% coverage thresholds), `npm audit --omit=dev --audit-level=high`, OpenAPI YAML contract check, JDK/Maven cache + Trivy (`v0.36.0`) filesystem vuln/secret/misconfig scan, and Compose dev + prod config validation + image builds.

---

## 14. Test Coverage & Actual Execution Results

| Suite | Command | Total | Passed | Failed | Skipped | Measured Coverage / Result |
|---|---|---:|---:|---:|---:|---|
| Backend Unit, Matrix & Slice | `cd backend && ./mvnw clean verify -B` | 895 | 895 | 0 | 0 | **88.93%** lines (`1060/1192`), **89.12%** instructions (`4982/5590`), **75.90%** branches (`337/444`), **82.94%** methods (`248/299`); `jacoco:check >= 0.80` **PASS** |
| Backend PostgreSQL ITs | `cd backend && ./mvnw clean verify -B` | 32 | 32 | 0 | 0 | **69.97%** lines (`834/1192`), **67.01%** instructions (`3746/5590`), **40.54%** branches (`180/444`); Testcontainers Postgres 16.15 **PASS** |
| Frontend Build & Lint | `cd frontend && npm run build && npm run lint` | — | — | 0 | 0 | `vite build` `336ms` (`2469` modules); `oxlint` `0` warnings / `0` errors across `57` files |
| Frontend Vitest + MSW | `cd frontend && npm run test:coverage` | 324 | 324 | 0 | 0 | **88.77%** lines, **87.10%** statements, **84.54%** functions, **82.39%** branches (`11` files) |
| Frontend Dependency Audit | `cd frontend && npm audit --omit=dev` | — | — | — | — | `found 0 vulnerabilities` |
| Docker Compose Dev & Prod Config | `docker compose config -q` + prod override check | — | — | — | — | Valid YAML & required-env fail-fast (`COMPOSE_CONFIG_BOTH_OK`) |
| Docker Images & Live HTTP Smoke | `docker compose build` + `.env` smoke + `compose.prod.yaml` runtime check | 13+ | Passed | 0 | 0 | Backend `249MB`, Frontend `76.9MB`; `ZERO_DEMO_PASS_IN_DIST`; `NGINX_EDGE_HARDENING_OK`; `FAILFAST_WEAK_DB_OK`; `ALL_LIVE_DOCKER_SMOKE_TESTS_PASSED`; `PROD_STACK_VERIFIED_OK` |
| GitHub Actions CI & Live Vercel Cloud (`v1.2.1`) | `gh run view 49303471948` & `https://event-pulse-rose.vercel.app` (`dpl_FXshbi45g5bvvneXwNXXT8n5HDBM`) | 4 jobs + 18 HTTP | Passed | 0 | 0 | CI 4/4 jobs green (`security-and-contracts` `52s`, `backend-verify` `1m17s`, `frontend-verify` `40s`, `docker-build-verify` `57s`); `LIVE_FINAL_VERCEL_E2E_PASSED` |

---

## 15. Issues Discovered & 16. Issues Fixed (Detailed Traceability)

### Issue 1 (P0): Admin Event Edit Silently Overwrites Live Seat Inventory
- **File & Line:** `backend/src/main/java/com/eventpulse/modules/event/domain/Event.java:91-114`, `backend/src/main/java/com/eventpulse/modules/event/service/EventService.java:99-123` (pre-audit)
- **Actual Problem:** `UpdateEventRequest` required `seatsAvailable` and `Event.updateDetails` unconditionally assigned `this.seatsAvailable = seatsAvailable`. Additionally `Event.releaseSeats` silently expanded `this.totalSeats` if returned seats exceeded capacity.
- **Why It Matters:** If tickets are booked between opening Edit Event and clicking Save, saving overwrites concurrent seat deductions, enabling overselling and inconsistent seat accounting when bookings cancel.
- **Root Cause:** Conflation of mutable event metadata with concurrency-controlled seat inventory.
- **Implemented Solution:** Replaced `Event.updateDetails` with metadata-only `Event.updateMetadata` (`Event.java:91`) plus guarded `Event.resetUnbookedCapacity` (`Event.java:112`) permitting capacity changes only when `getBookedSeatsCount() == 0` (`Event.java:126`), made `UpdateEventRequest.seatsAvailable` optional (`UpdateEventRequest.java:42`), blocked moving upcoming events into the past (`EventService.java:104`), and enforced capacity limits in `Event.releaseSeats` (`Event.java:142`).
- **Regression Tests Added:** `EventTest.preventsReplacingInventoryWithActiveBookingsAndPreventsReleasingPastCapacity`, `EventServiceTest.protectsBookedInventoryAndFutureScheduleDuringEventUpdate`, `EventBookingConcurrencyIT.preservesInventoryIntegrityAcrossConcurrentAddSeatsMetadataEditsAndCancellation`, `EventPulseE2EJourneyIT`, `AdminDashboardPage.test.tsx`.

### Issue 2 (P0): Concurrent Refresh Token Rotation Race
- **File & Line:** `backend/src/main/java/com/eventpulse/modules/auth/repository/RefreshTokenRepository.java:15-21`, `backend/src/main/java/com/eventpulse/modules/auth/service/AuthService.java:152-178`
- **Actual Problem:** `findWithUserByTokenHash` performed an unlocked `SELECT`, allowing parallel `/api/auth/refresh` requests carrying the same refresh cookie to simultaneously pass `!storedToken.isRevoked()` and mint multiple independent refresh tokens.
- **Why It Matters:** Violates single-use token rotation guarantees and disables atomic reuse-theft detection under simultaneous requests.
- **Root Cause:** Missing row-level locking on refresh token lookup.
- **Implemented Solution:** Added `@Lock(LockModeType.PESSIMISTIC_WRITE)` with `@QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"))` on `RefreshTokenRepository.findWithUserByTokenHash` (`RefreshTokenRepository.java:21-31`).
- **Regression Test Added:** `AuthConcurrencyIT.allowsOnlySingleTransactionToRotateRefreshTokenUnderConcurrentRace` (8 concurrent threads on PostgreSQL 16: strictly 1 succeeds, 7 fail with `BadCredentialsException`, and active tokens revoke).

### Issue 3 (P1): Proxy Header IP Spoofing Bypasses Authentication Rate Limiter
- **File & Line:** `backend/src/main/resources/application.yml:36`, `frontend/nginx.conf:34`
- **Actual Problem:** Spring Boot `server.forward-headers-strategy: framework` blindly trusted client-supplied `X-Forwarded-For` headers from any origin, while Nginx appended client headers via `$proxy_add_x_forwarded_for`.
- **Why It Matters:** An attacker could attach randomized `X-Forwarded-For` headers on `POST /api/auth/login` or `/register` and completely bypass `AuthRateLimitFilter`.
- **Root Cause:** Misaligned Spring forward-header trust strategy vs Nginx proxy header forwarding.
- **Implemented Solution:** Switched to `server.forward-headers-strategy: native` with Tomcat `RemoteIpValve` restricted to private proxy CIDRs (`application.yml:36-41`), and updated Nginx to overwrite `X-Forwarded-For` with `$remote_addr` (`nginx.conf:34`).
- **Regression Check:** Verified Nginx header forwarding & rate limiter unit coverage (`AuthRateLimitFilterTest`).

### Issue 4 (P1): Cookie Endpoints Lack Explicit Origin/CSRF Defense When CSRF Disabled
- **File & Line:** `backend/src/main/java/com/eventpulse/modules/auth/security/SecurityConfig.java:56`
- **Actual Problem:** CSRF was globally disabled while `/api/auth/refresh` and `/api/auth/logout` authenticate exclusively via the `ep_refresh` cookie.
- **Why It Matters:** Reliance solely on `SameSite=Strict` without explicit Origin/Referer/`Sec-Fetch-Site` validation weakens defense-in-depth against browser CSRF/same-site subdomain vectors.
- **Root Cause:** Cookie endpoints lacked origin-verification filtering.
- **Implemented Solution:** Added [`CookieOriginValidationFilter.java`](../backend/src/main/java/com/eventpulse/modules/auth/security/CookieOriginValidationFilter.java) (`CookieOriginValidationFilter.java:33`) rejecting cross-site `Sec-Fetch-Site` or untrusted `Origin`/`Referer` headers on cookie-authenticated auth endpoints with `403 ProblemDetail`, registered in `SecurityConfig`.
- **Regression Tests Added:** `CookieOriginValidationFilterTest` (3 tests), `AuthControllerTest.refreshRotatesCookieAndLogoutClearsCookie` cross-origin assertions, and live Docker smoke check (`403` on `Sec-Fetch-Site: cross-site`).

### Issue 5 (P1): Weak Production JWT Entropy & Silent Empty Production Defaults
- **File & Line:** `backend/src/main/java/com/eventpulse/modules/auth/security/JwtService.java:43-48`, `backend/src/main/resources/application-prod.yml:5`, `backend/src/main/java/com/eventpulse/EventPulseApplication.java:6`
- **Actual Problem:** `JwtService` only rejected 3 placeholder substrings (accepting low-entropy repeating secrets like `"a".repeat(64)`), `prod` allowed blank `POSTGRES_PASSWORD:` at early startup or `APP_SEED_ENABLED=true`, and Spring logged a generated security password in slice/boot startup.
- **Why It Matters:** Increases risk of insecure production boots or accidental admin demo credential exposure.
- **Root Cause:** Missing Shannon-entropy checks, early prod startup config validator, and explicit fail-closed `UserDetailsService`.
- **Implemented Solution:** Added `JwtService.validateProductionSecret` & `shannonEntropyBitsPerChar` (`JwtService.java:68-83`), [`ProductionConfigurationValidator.java`](../backend/src/main/java/com/eventpulse/common/config/ProductionConfigurationValidator.java) (`@Profile("prod")` `BeanFactoryPostProcessor`), and fail-closed `SecurityConfig.userDetailsService()` (`SecurityConfig.java:113`) + `UserDetailsServiceAutoConfiguration` exclusion.
- **Regression Tests Added:** `JwtServiceTest.rejectsPlaceholderSecretInProdProfile` (extended with low-entropy checks) and `ProductionConfigurationValidatorTest` (3 tests).

### Issue 6 (P1): Missing Booking Idempotency & Sequence-Free Booking References
- **File & Line:** `backend/src/main/java/com/eventpulse/modules/booking/controller/BookingController.java:41`, `backend/src/main/java/com/eventpulse/modules/booking/service/BookingService.java:83-153`
- **Actual Problem:** Repeated `POST /api/events/{id}/book` retries on timeout created duplicate bookings; 6-character random booking references lacked DB sequence collision immunity.
- **Why It Matters:** Double-reserves seats and charges users twice on network retry storms.
- **Root Cause:** Absence of `Idempotency-Key` persistence table and sequence-backed reference generation.
- **Implemented Solution:** Created Flyway `V3__booking_idempotency_and_inventory_constraints.sql` (`booking_reference_seq` + `booking_idempotency_keys`), implemented `BookingService.bookTicketsIdempotent` (`BookingService.java:111`), sequence-backed `generateBookingReference` (`BookingService.java:258`), `BookingController` `Idempotency-Key` + `200`/`X-Idempotency-Replayed` support (`BookingController.java:50`), and frontend retry-key persistence in `BookTicketsModal.tsx`.
- **Regression Tests Added:** `BookingServiceTest`, `BookingControllerTest`, `FlywaySchemaMigrationIT`, `EventBookingConcurrencyIT.deduplicatesConcurrentRetriesSharingIdempotencyKey` (10 concurrent threads), `EventPulseE2EJourneyIT`, `EventsDashboardPage.test.tsx`.

### Issue 7 (P1): Unescaped `LIKE` Wildcards & Microsecond Date-Range Precision
- **File & Line:** `backend/src/main/java/com/eventpulse/modules/event/repository/EventSpecifications.java:25-32`, `backend/src/main/java/com/eventpulse/modules/event/controller/FlexibleDateTimeParser.java:24`, `frontend/src/features/events/api/eventsApi.ts:14-35`
- **Actual Problem:** Search terms containing `%`, `_`, or `\` acted as SQL wildcards; `FlexibleDateTimeParser` truncated end-of-day to `.999` ms (missing `.999500` PostgreSQL microseconds) while frontend hardcoded UTC midnight instead of local user timezone bounds and stopped at `23:59:59.000Z`.
- **Why It Matters:** Searches for literal `"100%"` matched every event, and end-of-day events were omitted.
- **Root Cause:** Unescaped `cb.like(...)` patterns and imprecise date boundary helpers.
- **Implemented Solution:** Added `EventSpecifications.toContainsLikePattern` with `ESCAPE '\'` (`EventSpecifications.java:52`), microsecond end-of-day `.999_999_000` in `FlexibleDateTimeParser`, and local-day ISO boundary normalization in `eventsApi.ts:14` + `eventsApi.test.ts`.
- **Regression Tests Added:** `EventSearchRepositoryIT.escapesLikeWildcardsAndHonorsMidnightFinalMicrosecondAndOffsetBoundaries`, `FlexibleDateTimeParserTest`, `eventsApi.test.ts`.

### Issue 8 (P1): Hardcoded Admin Demo Credentials in Compiled Frontend Bundle
- **File & Line:** `frontend/src/features/auth/pages/LoginPage.tsx:115-123` (pre-audit)
- **Actual Problem:** `AdminPass123!` and `AttendeePass123!` were hardcoded directly in `LoginPage.tsx`, compiled into production `dist/`.
- **Why It Matters:** Embeds administrative demo credentials inside production client artifacts.
- **Root Cause:** Missing build-time environment flag gating on quick-fill helper UI.
- **Implemented Solution:** Gated optional demo UI cleanly behind `import.meta.env.VITE_ENABLE_DEMO_LOGIN === 'true'` reading `VITE_DEMO_*` environment variables (`LoginPage.tsx:58`), allowing Vite dead-code elimination to strip the block in production builds.

### Issue 9 (P1): Unbounded Rate Limiter Map & Page-Only Aggregate KPI Cards
- **File & Line:** `AuthRateLimitFilter.java:66-70`, `AdminDashboardPage.tsx:22-37`, `MyBookingsPage.tsx:16-22`
- **Actual Problem:** In-memory rate limiter could grow beyond 5,000 keys during active-window IP floods; Admin & Bookings dashboards computed "Total Available Seats", "Sold Out Events", "Confirmed Orders", and "Total Confirmed Value" purely across page 0 while omitting pagination navigation.
- **Why It Matters:** Memory exhaustion vector on DoS bursts; misleading metrics for datasets exceeding 1 page.
- **Root Cause:** Expiry-only cleanup without hard cap; absent server summary endpoints and pagination UI.
- **Implemented Solution:** Enforced `HARD_CAP = 10_000` oldest-entry eviction in `AuthRateLimitFilter`, added `/api/admin/events/summary` & `/api/bookings/me/summary` backend endpoints, and wired `PaginationControls` (`size = 20`) + summary KPI queries in `AdminDashboardPage.tsx` and `MyBookingsPage.tsx`.
- **Regression Tests Added:** `AuthRateLimitFilterTest`, `AdminEventControllerTest`, `BookingControllerTest`, `EventPulseE2EJourneyIT`, `AdminDashboardPage.test.tsx`, `MyBookingsPage.test.tsx`.

### Issue 10 (P2): Frontend Numeric Validation Coercion, Modal Focus Trap, Compose Port Binding & Dead Files
- **File & Line:** `BookTicketsModal.tsx`, `AddSeatsModal.tsx`, `EventFormModal.tsx`, `Modal.tsx`, `compose.yaml`, `.github/workflows/ci.yml`, `EventServiceTest.java`
- **Implemented Solutions:**
  - Switched `BookTicketsModal` & `AddSeatsModal` to raw-string validation (`type="text" inputMode="numeric"`, `validateTicketInput`, `validateSeatsInput`), and replaced `z.coerce.number()` in `EventFormModal` (`PRICE_PATTERN`) so blank/decimal/negative inputs fail validation clearly without coercing to `0` or truncating decimals.
  - Added keyboard `Tab`/`Shift+Tab` focus trap, initial focus placement, body scroll lock, and close focus restoration in `Modal.tsx` (tested in `Primitives.test.tsx`).
  - Bound Compose `postgres`/`backend` dev ports strictly to `127.0.0.1`, added `read_only` + `tmpfs` on `frontend`, added `compose.prod.yaml`, added Vitest coverage thresholds (`vite.config.ts`), added Trivy/OpenAPI/prod Compose CI checks (`.github/workflows/ci.yml`), deleted unused `frontend/public/icons.svg` & `frontend/README.md`, and eliminated `EventServiceTest` raw generic compiler warning.

### Issue 11 (P1/P2): Edge-Case Defects Surfaced by 1,227-Case Stress Testing (`JwtService`, `eventsApi`, `Modal`)
- **Files:** `JwtService.java:126-135`, `frontend/src/features/events/api/eventsApi.ts:12-40`, `frontend/src/components/ui/Modal.tsx:52-65`
- **Actual Problems Found:**
  1. `JwtService.parseAndValidate` passed `claims.get("role", String.class)` directly to `Role.valueOf(...)`, causing `NullPointerException` (unhandled 500) instead of returning `Optional.empty()` when an HS256 JWT lacked a `role`, `sub`, `email`, or `name` claim.
  2. `normalizeStartDateParam` / `normalizeEndDateParam` in `eventsApi.ts` allowed JavaScript `new Date(year, month, day)` rollover on impossible `YYYY-MM-DD` strings (e.g., `2026-99-99` silently became year `2034`) and parsed bare numeric strings (`123456`).
  3. `Modal.tsx` `requestAnimationFrame` unconditionally forced focus to the first focusable modal control even when the user/script had already focused an inner field within the first frame.
- **Implemented Solutions & Regression Tests:** Guarded missing claims in `JwtService.parseAndValidate`, validated exact calendar components + rejected pure-digit strings in `eventsApi.ts`, skipped auto-focus in `Modal.tsx` when `dialog.contains(document.activeElement) && document.activeElement !== dialog`, and verified across `AuthSecurityMatrixTest`, `validationMatrix.test.ts`, and `ModalValidationMatrix.test.tsx`.

### Issue 12 (P1/P2): DRY Cleanup, Scheduled Maintenance Reapers, Edge 404 Hardening & Strong `.env` Configuration
- **Files:** [`ProblemResponseSupport.java`](../backend/src/main/java/com/eventpulse/common/web/ProblemResponseSupport.java), [`SchedulingConfig.java`](../backend/src/main/java/com/eventpulse/common/config/SchedulingConfig.java), [`AuthMaintenanceService.java`](../backend/src/main/java/com/eventpulse/modules/auth/service/AuthMaintenanceService.java), [`BookingMaintenanceService.java`](../backend/src/main/java/com/eventpulse/modules/booking/service/BookingMaintenanceService.java), `User.java`, `nginx-security-headers.conf`, `nginx.conf`, `frontend/src/lib/validation.ts`, `frontend/src/lib/formatters.ts`, `compose.yaml`, `.env.example`
- **Implemented Solutions:**
  - Consolidated 4x duplicated security RFC 7807 `ProblemDetail` writers and 2x `stripTrailingSlash` helpers into shared [`ProblemResponseSupport.java`](../backend/src/main/java/com/eventpulse/common/web/ProblemResponseSupport.java), verified by `ProblemResponseSupportTest`.
  - Centralized email normalization via `User.normalizeEmail` across entity construction and `AuthService`.
  - Resolved scheduled table maintenance (`V3` tech debt) with [`AuthMaintenanceService`](../backend/src/main/java/com/eventpulse/modules/auth/service/AuthMaintenanceService.java) (reaping expired tokens and >24h stale revoked tokens while preserving short-term reuse detection) and [`BookingMaintenanceService`](../backend/src/main/java/com/eventpulse/modules/booking/service/BookingMaintenanceService.java) (purging expired `booking_idempotency_keys`), verified on real PostgreSQL 16 in `MaintenanceCleanupIT`.
  - Extracted shared `nginx-security-headers.conf` snippet (eliminating 3x header duplication in `nginx.conf`) and added explicit Nginx `404` rules on `/v3/api-docs*`, `/swagger-ui*`, and `/actuator/*` so docs/ops paths cannot fall back to SPA `index.html`.
  - Extracted `validatePositiveWholeInteger` (`frontend/src/lib/validation.ts`) and `formatCategoryLabel` (`frontend/src/lib/formatters.ts`) across `BookTicketsModal`, `AddSeatsModal`, `EventFormModal`, and `EventFilterBar`.
  - Provisioned cryptographically generated high-entropy secrets in gitignored `.env` (`32`-char `POSTGRES_PASSWORD`, `86`-char `JWT_SECRET`, `24`-char dev seed passwords) and wired `.env` forwarding cleanly in `compose.yaml`.

### Issue 13 (`v1.2.1`): Cloud Deployment Step Latency, `Persistable` Insert Extra Reads & `dependency:go-offline` Docker Stalls
- **Files:** [`SecurityConfig.java`](../backend/src/main/java/com/eventpulse/modules/auth/security/SecurityConfig.java), [`BaseEntity.java`](../backend/src/main/java/com/eventpulse/common/domain/BaseEntity.java), [`BookingIdempotencyKey.java`](../backend/src/main/java/com/eventpulse/modules/booking/domain/BookingIdempotencyKey.java), [`RefreshTokenRepository.java`](../backend/src/main/java/com/eventpulse/modules/auth/repository/RefreshTokenRepository.java), [`AuthService.java`](../backend/src/main/java/com/eventpulse/modules/auth/service/AuthService.java), [`application-prod.yml`](../backend/src/main/resources/application-prod.yml), [`backend/Dockerfile`](../backend/Dockerfile), [`useAuthStore.ts`](../frontend/src/features/auth/store/useAuthStore.ts), [`App.tsx`](../frontend/src/App.tsx), [`useEventsQuery.ts`](../frontend/src/features/events/hooks/useEventsQuery.ts), [`useBookings.ts`](../frontend/src/features/bookings/hooks/useBookings.ts), [`useAdminEvents.ts`](../frontend/src/features/admin/hooks/useAdminEvents.ts), [`Navbar.tsx`](../frontend/src/components/layout/Navbar.tsx)
- **Root Causes & Fixes:**
  - `BCryptPasswordEncoder(12)` added ~300ms CPU delay per auth call on cloud container vCPUs (`app.security.bcrypt-strength: 10` cuts hashing/verify cost ~4x while remaining compatible with `$2a$12$` hashes).
  - `BookingIdempotencyKey` pre-assigned UUID without `Persistable<UUID>`, and `BaseEntity.version = 0L` triggered Spring Data `em.merge()` extra pre-insert `SELECT`s over Neon WAN; fixed both to direct `em.persist()` + single-statement `RefreshTokenRepository.revokeByTokenHash` for logout.
  - Tuned Hikari (`minimum-idle: 2`, `keepalive-time: 60000`, `idle-timeout: 180000`) and response compression (`min-response-size: 512`), and replaced bloated `dependency:go-offline` in `backend/Dockerfile` with scoped `dependency:resolve -DincludeScope=runtime -B`.
  - Removed blocking `await queryClient.invalidateQueries(...)` chains across booking/cancellation/admin mutations (immediate `setQueriesData` cache patch + background invalidation), initialized `isHydrated: !hasSessionHint()`, preloaded lazy route chunks concurrently with boot refresh and on nav hover/focus, and set `staleTime: 30_000` + `refetchOnWindowFocus: false`.

### Issue 14 (`v1.2.1` Release Validation): CI Trivy Tag/Rate-Limit, Transitive Java CVEs, `DS-0002`, and Vercel `APP_SEED_ENABLED` Startup Failure
- **Files:** [`.github/workflows/ci.yml`](../.github/workflows/ci.yml), [`backend/pom.xml`](../backend/pom.xml), [`frontend/Dockerfile`](../frontend/Dockerfile), [`backend/Dockerfile`](../backend/Dockerfile)
- **Actual Problems Found on Release Push:**
  1. `security-and-contracts` failed in CI run `49299868513` (`Unable to resolve action aquasecurity/trivy-action@0.30.0` — upstream release tags use the `v` prefix) and lacked a warm `~/.m2` cache, risking Maven Central `429 Too Many Requests` during Trivy `pom.xml` scanning.
  2. Live Vercel container (`dpl_8dguDY2xG2xoLHU6XwFcw6oXrfXr`) initially crashed with `HTTP 500 FUNCTION_INVOCATION_FAILED` because Vercel's prior deployment config still held `APP_SEED_ENABLED=true`, triggering `ProductionConfigurationValidator` fail-fast on startup.
  3. Local Trivy audit flagged `14` `CRITICAL`/`HIGH` Java CVEs in Spring Boot `3.5.16` transitive dependencies (`tomcat-embed-core`, `jackson-core`/`databind`, `postgresql`, `spring-webmvc`) and `DS-0002` (`USER` instruction not explicit in `frontend/Dockerfile`).
- **Implemented Solutions & Verified Results:**
  - Updated `.github/workflows/ci.yml` to `aquasecurity/trivy-action@v0.36.0` preceded by `actions/setup-java@v4` (`cache: maven`) + `./mvnw dependency:resolve -B`.
  - Pinned `<tomcat.version>10.1.63</tomcat.version>`, `<jackson-bom.version>2.21.10</jackson-bom.version>`, and `<postgresql.version>42.7.15</postgresql.version>` in `backend/pom.xml`, eliminating `12/14` Java CVEs cleanly (leaving only `CVE-2026-47884` & `CVE-2026-47890` on `spring-webmvc 6.2.19`, affecting unused `XsltView` and `SSE` paths whose fix requires Spring Framework 7).
  - Added explicit `USER nginx` (`uid=101`) to `frontend/Dockerfile`, reducing Trivy Dockerfile & secret findings to `0` across the repository.
  - Set `APP_SEED_ENABLED=false` across Vercel `Production` and `Preview`, reducing remote container build duration to `1m 37s` (`dpl_FXshbi45g5bvvneXwNXXT8n5HDBM`) with Flyway `V3` applied on Neon PostgreSQL `18.7` and all `18` live HTTP E2E checks passing (`LIVE_FINAL_VERCEL_E2E_PASSED`).

---

## 17. Remaining Issues & Gaps

- **In-Memory Rate Limiter Single-Instance Scope:** `AuthRateLimitFilter` remains JVM-local (`ConcurrentHashMap`). **Multi-replica cloud deployments** will each maintain separate 30 req/min counters unless fronted by an edge/Redis rate limiter.
- **`prompts/antigravity-session-transcript.jsonl` Historical Local Dev Tokens:** Lines `527` and `533` still contain two short-lived dev JWT outputs from an earlier session (`v1.0.0`) because rewriting committed history or mutating archived transcripts requires explicit owner authorization. In production and updated local `.env`, cryptographically independent random secrets are provisioned so those historical ephemeral tokens are invalid.
- **Spring Framework `6.2.19` Advisories (`CVE-2026-47884`, `CVE-2026-47890`):** Both advisories target `XsltView` and `SSE` paths unused by EventPulse and require Spring Framework `7.0.9` (major framework generation jump outside Spring Boot `3.5.x`); all `12` patchable Tomcat, Jackson, and PostgreSQL JDBC CVEs were remediated.
- **Chrome DevTools Live Browser UI Check (`v1.1.0`/`v1.2.1`):** Real-browser walkthrough against Chrome DevTools MCP was **Blocked by environment** (`DevToolsActivePort` missing because Chrome remote debugging was not active). Frontend behavior remains verified via Vitest + MSW (`324/324`), Nginx container HTTP checks, and live Vercel HTTPS REST E2E (`18/18`).

---

## 18. Technical Debt

1. **Nginx `unsafe-inline` Style CSP (`nginx-security-headers.conf`, `vercel.json`):** Allows `style-src 'self' 'unsafe-inline'` for toast/runtime styles (`sonner`); script CSP remains strictly `'self'`.
2. **Demo Seed Credentials on Showcase Deployments:** Keep Vercel preview/showcase demo deployments isolated with `APP_SEED_ENABLED` strictly separated from any real user database.

---

## 19. Design Decisions & Trade-offs

- **Unidirectional Dependency Enforcement (`ADR-004`):** Enforced `Event.getBookedSeatsCount()` (`totalSeats - seatsAvailable`) inside `Event` rather than cross-calling `BookingRepository` from `EventService`. Trade-off: relies on all seat mutations flowing through domain methods / DB check constraints (`total_seats >= seats_available`), preserving zero circular dependencies.
- **Explicit Cookie Origin Validation vs Spring Token CSRF (`CookieOriginValidationFilter`):** Because `Authorization: Bearer` APIs plus CLI/automated clients share `/api/**` and `ep_refresh` carries `SameSite=Strict`, rejecting untrusted `Origin`, `Referer`, and `Sec-Fetch-Site: cross-site` provides strong browser CSRF mitigation without breaking non-browser REST tests.
- **Bounded Eviction on Rate Limiter vs Blocking New Legitimate IPs:** Hard-capping tracked keys at 10,000 by evicting oldest window entries prevents OOM during distributed floods cleanly.

---

## 20. Production-Readiness Assessment

**Verdict: Production-Ready for Single-Primary Modular Monolith Deployments** (subject to standard secret provisioning in `compose.prod.yaml` / Vercel and horizontal gateway rate-limiting if scaled to multiple backend replicas).

- Domain & DB invariants verified on real PostgreSQL 16 under heavy multithreaded contention.
- Production profile fails fast on missing/weak DB password, low-entropy/placeholder JWT secrets, wildcard CORS, or accidental demo seeding.
- Read-only non-root containers verified healthy end-to-end.

---

## Final Verification Matrix

| Check | Command | Result | Verification Status & Evidence |
|---|---|---|---|
| **Backend build & zero-warning compile** | `cd backend && ./mvnw clean verify -B` | **Pass** | **Verified:** Compiled 67 main + 33 test files (`--release 21`), 0 `javac` compiler warnings |
| **Backend unit, matrix & slice tests** | `cd backend && ./mvnw clean verify -B` | **Pass** | **Verified:** 895 tests run, 0 failures, 0 skipped; JaCoCo **88.93%** lines (`1060/1192`), **89.12%** instructions, **75.90%** branches; `jacoco:check >= 0.80` passed |
| **PostgreSQL 16 integration & concurrency tests** | `cd backend && ./mvnw clean verify -B` | **Pass** | **Verified:** 32 Testcontainers ITs run, 0 failures, 0 skipped; **69.97%** lines; verified booking/reference stress (25 threads), double-cancel, idempotency storm, refresh race, 16 PostgreSQL search query matrices, metadata edit + cancel, and scheduled cleanup queries |
| **Frontend build (`tsc` + Vite)** | `cd frontend && npm run build` | **Pass** | **Verified:** Built cleanly (`336ms` Vite build, `2469` modules); `ZERO_DEMO_PASS_IN_DIST` confirmed across Nginx dist assets |
| **Frontend lint (`oxlint`)** | `cd frontend && npm run lint` | **Pass** | **Verified:** `0` warnings, `0` errors across `57` files (`116` rules) |
| **Frontend tests & coverage thresholds** | `cd frontend && npm run test:coverage` | **Pass** | **Verified:** 11 files / 324 tests passed (`0` failed, `0` skipped); **88.77%** lines, **87.10%** stmts, **84.54%** funcs, **82.39%** branches |
| **Frontend dependency security audit** | `cd frontend && npm audit --omit=dev` | **Pass** | **Verified:** `found 0 vulnerabilities` |
| **YAML, JSON & Compose configs** | `YAML.safe_load` + `docker compose config -q` (dev & prod) | **Pass** | **Verified:** `ci.yml` & `openapi.yaml` valid; `docker compose config -q` passed for both dev and prod |
| **Docker Compose dev & prod runtime** | `docker compose build` + `compose.prod.yaml` (`ep-prod-final`) + Nginx `404` checks | **Pass** | **Verified:** `event-pulse-backend` (`249MB`, `uid=100(spring)`), `event-pulse-frontend` (`76.9MB`, `uid=101(nginx)`), `/` `200`, `/v3/api-docs` & `/actuator/health` `404`, `PROD_STACK_VERIFIED_OK` |
| **CI Trivy scan & GitHub Actions remote runner** | `gh run view 49303471948` (`.github/workflows/ci.yml`) & `trivy fs` | **Pass** | **Verified:** 4/4 CI jobs passed (`security-and-contracts` `52s`, `backend-verify` `1m17s`, `frontend-verify` `40s`, `docker-build-verify` `57s`); Trivy reported `0` secrets, `0` Docker misconfigs, `0` npm vulns, and `2` upstream-major-only `spring-webmvc 6.2.19` advisories (unused XSLT/SSE) |
| **Live Vercel Production Deployment (`v1.2.1`)** | Live Python E2E script on `https://event-pulse-rose.vercel.app` (`dpl_FXshbi45g5bvvneXwNXXT8n5HDBM`) | **Pass** | **Verified:** `LIVE_FINAL_VERCEL_E2E_PASSED` (`18/18` checks: Flyway `V3` on Neon PG 18.7, `APP_SEED_ENABLED=false`, warm readiness `0.376s–0.454s`, register/login `0.44s–0.93s`, booking + idempotency + cancel + seat restoration, evil-origin `403`, refresh rotation, logout) |
| **Chrome DevTools live browser UI** | Browser subagent on `http://localhost:3099` | **Blocked** | **Blocked by environment:** Chrome `DevToolsActivePort` missing (remote debugging not active) |
