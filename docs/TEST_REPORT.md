# Test Report — EventPulse

**Verification Date:** 2026-12-14  
**Environments Verified:** Java 21 bytecode (`--release 21`) on OpenJDK 27, Spring Boot 3.5.16, PostgreSQL 16.15 (Testcontainers 1.21.4 & Docker Compose v2), React 19 + TypeScript 7 + Vite 8.4.2 + Vitest 5.1.2 + MSW 3.

---

## 1. Execution Summary

**Total Automated Unit, Integration & UI Test Executions (`v1.2.1`):** **1,251** (`927` Backend + `324` Frontend) — **1,251 passed, 0 failed, 0 skipped**.

| Suite | Command | Total | Passed | Failed | Skipped | Coverage / Result |
|---|---|---:|---:|---:|---:|---|
| **Backend Unit, Matrix & Slice (`@WebMvcTest` / JUnit 5)** | `cd backend && ./mvnw clean verify -B` | 895 | 895 | 0 | 0 | **88.93%** lines (`1060/1192`), **89.12%** instructions (`4982/5590`), **75.90%** branches (`337/444`), **82.94%** methods (`248/299`); `jacoco:check >= 0.80` **PASS** |
| **Backend PostgreSQL 16 ITs (`@Testcontainers`)** | `cd backend && ./mvnw clean verify -B` | 32 | 32 | 0 | 0 | **69.97%** lines (`834/1192`), **67.01%** instructions (`3746/5590`), **40.54%** branches (`180/444`) |
| **Frontend Component, Matrix & MSW Suites (Vitest + RTL)** | `cd frontend && npm run build && npm run lint && npm run test:coverage && npm audit --omit=dev` | 324 | 324 | 0 | 0 | **88.77%** lines, **87.10%** statements, **84.54%** functions, **82.39%** branches across `11` files; `0` oxlint warnings; `0` prod vulnerabilities |
| **Containerized Dev & Prod Stacks + Live HTTP Smoke** | `docker compose build` + `compose.prod.yaml` (`ep-prod-final`) + Nginx `404` checks | Passed | Passed | 0 | 0 | `frontend` `uid=101(nginx)` & `backend` `uid=100(spring)` non-root `read_only`, `/` `200`, `/v3/api-docs` & `/actuator/health` `404`, `PROD_STACK_VERIFIED_OK` |
| **GitHub Actions CI & Trivy Scan (`v1.2.1`)** | `gh run view 49303471948` (`EventPulse CI`) & local `trivy fs` | 4 jobs | 4 | 0 | 0 | `security-and-contracts` (`52s`), `backend-verify` (`1m17s`), `frontend-verify` (`40s`), `docker-build-verify` (`57s`); Trivy: `0` secrets, `0` misconfigs, `0` npm vulns, 12/14 Java CVEs patched (remaining 2: `spring-webmvc 6.2.19` XSLT/SSE unused -> `7.0.9`) |
| **Live Cloud Production E2E (`v1.2.1`)** | Live Python E2E script against `https://event-pulse-rose.vercel.app` (`dpl_FXshbi45g5bvvneXwNXXT8n5HDBM`) | 18 checks | 18 | 0 | 0 | `LIVE_FINAL_VERCEL_E2E_PASSED`: Flyway `V3` on Neon PG 18.7, `APP_SEED_ENABLED=false`, cold readiness `15.196s` / warm `0.376s–0.454s`, register/login `0.44s–0.93s`, idempotent booking `0.416s–0.681s`, cancel + seat restoration, evil-origin `403`, refresh rotation & logout |
| **Chrome DevTools Live Browser UI** | Browser subagent (`localhost:3099`) | — | — | — | — | **Blocked by environment** (`DevToolsActivePort` missing; Chrome remote debugging not active) |

---

## 2. Backend Test Inventory (`cd backend && ./mvnw clean verify -B`)

### Unit, Combinatorial Matrix & Slice Suites (895 tests across 25 classes, `0` warnings)
- `AuthSecurityMatrixTest` (`314` parameterized cases):
  - **JWT Short-Byte & Multi-Byte UTF-8 Rejection (`9`)**: Rejects `null`, empty, and UTF-8 secrets `< 64` bytes including multi-byte CJK/accented/emoji secrets.
  - **JWT Prod Weak/Placeholder Rejection (`47`)**: Rejects all 10 placeholder markers (lower/upper/suffix), low distinct character secrets (`1..9`), and skewed-frequency Shannon entropy secrets (`< 3.2` bits/char).
  - **JWT Strong Prod Secret Roundtrip (`28`)**: Verified claim preservation across strong random secrets, roles (`USER`/`ADMIN`), and TTLs.
  - **JWT Clock Expiry Boundaries (`25`)**: Exact `issuedAt`, mid-life, `ttl - 1s` valid vs `ttl + 1s` & `+86400s` expired boundaries across TTLs `30..3600s`.
  - **JWT Tamper & Missing-Claim Rejection (`12`)**: Rejects blank/truncated/`alg=none`/wrong-key/tampered payload/tampered signature/invalid-role/`missing-role` tokens cleanly via `Optional.empty()`.
  - **Cookie Origin/CSRF Policy Matrix (`131`)**: Full matrix across `GET`/`PUT`/`DELETE`/`PATCH`/`OPTIONS` & `POST` on `/api/auth/refresh`, `/api/auth/refresh/`, `/api/auth/logout`, `/api/auth/logout/`, `/api/auth/login`, `/api/events`, verifying `Sec-Fetch-Site: cross-site` blocking (`403 ProblemDetail`), trusted/untrusted `Origin` port/scheme normalization, and `Referer` fallback.
  - **Origin Normalization (`11`)**: Default port stripping (`:80`, `:443`), uppercase host lowercasing, `"null"`, relative URI, and invalid URI rejection.
  - **Account Lockout State Transitions (`22`)**: Exact failure increment thresholds (`3`, `5`, `8`), nanosecond expiry boundary (`lockedUntil - 1ns` vs `lockedUntil`), and `resetLoginFailures()`.
  - **Production Config Validator (`29`)**: Weak/blank/placeholder DB passwords, `app.seed.enabled=true`, wildcard `*` CORS lists, and valid prod configurations.
- `EventAndSearchMatrixTest` (`200` parameterized cases):
  - **Capacity Conservation Chains (`48`)**: Sequential `reserveSeats` -> `releaseSeats` -> `addSeats` invariants across initial capacities `1..200`.
  - **Invalid Inventory Operations (`20`)**: Negative/zero counts, oversells, over-capacity releases, and `Math.addExact` `Integer.MAX_VALUE` overflow checks.
  - **Unbooked Capacity Reset Guard (`18`)**: Blocks `resetUnbookedCapacity` whenever active bookings exist (`409` conflict), allows after full release (`booked == 0`), rejects negative capacity.
  - **Code Normalization, Price & Lifecycle (`11`)**: Blank/null code & negative/null price rejections, `!hasStarted` vs `hasStarted` nanosecond boundaries, idempotent `markDeleted`.
  - **Category Conversion (`30`)**: All 7 `EventCategory` values in upper/lower/padded casing + blank/null/unknown rejection in both `EventCategory.fromString` and `StringToEventCategoryConverter`.
  - **Date-Time Parsing (`50`)**: ISO offsets (`Z`, `+05:30`, `-07:00`), leap days (`2024-02-29`, `2028-02-29`), date-only midnight vs microsecond end-of-day (`23:59:59.999999Z`), and invalid calendar/format strings.
  - **Escaped `LIKE` Patterns, Range Validation & Schedule Guards (`23`)**: Verifies `%`, `_`, and `\` SQL wildcard escaping with `ESCAPE '\'`, `dateFrom > dateTo` & `minPrice > maxPrice` bounds, and unstarted-to-past edit rejection.
- `BookingAndApiContractMatrixTest` (`188` parameterized cases):
  - **Exact `BigDecimal` Price Snapshots & Invalid Counts (`53`)**: Exact totals across `0.00..9999.99` x `1..50` tickets; rejects `0`, `-1`, `-10`, `Integer.MIN_VALUE`.
  - **Cancellation Invariant Matrix (`16`)**: Exhaustive boolean matrix (`sameOwner` x `alreadyCancelled` x `eventStarted` x `eventDeleted`) enforcing `403` vs `409` vs `200` seat restoration.
  - **Idempotency Key Semantics (`30`)**: Blank/null opt-out, trimmed valid keys (`1..128` chars) new vs replay vs differing `eventId`/`tickets` (`409`), and `> 128` char rejection (`400`).
  - **Sequence-Backed Booking Reference Format (`42`)**: Verifies `BK-<YYYY>-<BASE36SEQ>-<RAND>` length `18..24` and non-ambiguous character set across years and magnitudes up to `5,000,000,000`.
  - **Fixed-Window Rate Limiter Matrix (`21`)**: Path trailing-slash normalization, `429` + `Retry-After`, spoofed `X-Forwarded-For` immunity, independent IP counters, and exact window rollover reset.
  - **REST JSON Coercion & ProblemDetail Matrix (`26`)**: Standalone MockMvc (`ACCEPT_FLOAT_AS_INT = false`) validating `0`, negative, `0.5`, `1.5`, `2.0`, `"two"`, `"2px"`, overflow numbers, malformed JSON, bad UUIDs, `404`/`409`/`201`/`200` (`X-Idempotency-Replayed`).
- `AuthAndEventRestContractMatrixTest` (`102` parameterized cases):
  - **Registration & Cookie Security (`20`)**: `fullName`/`email`/`password` boundaries and `HttpOnly; SameSite=Strict; Secure` toggle.
  - **Login Validation & Lockout (`7`)**: Email/password `@Valid` rejections and `423 Locked` + `Retry-After` header propagation.
  - **Create vs Update Event DTO Validation (`43`)**: Complete boundary matrix across `eventCode` (`2..40`), `name` (`2..180`), `description` (`<=2000`), `venue` (`2..180`), `category`, `ticketPrice` (`>=0`, `<=10,2`), and `seatsAvailable` (required `>=1` on create, optional on metadata edit).
  - **Add-Seats Bounds (`10`)**: `null`, `0`, `-5`, `10.5`, `1000001`, strings vs `1`, `50`, `1,000,000`.
  - **Search Query Precedence & PageResponse (`22`)**: Invalid query types/dates, `dateFrom` vs `startDate` precedence, lowercase categories, and `PageImpl` metadata mapping.
- `DatabaseUrlEnvironmentPostProcessorMatrixTest` (`17` parameterized cases): `postgres://` / `postgresql://` / `jdbc:` normalization, URL-encoded credentials, SSL query preservation, `DATABASE_URL_UNPOOLED` Flyway overrides, explicit URL precedence, and invalid scheme/host rejection.
- **Core Unit & `@WebMvcTest` Slice Suites (`74` tests)**: `ProductionConfigurationValidatorTest` (`3`), `DatabaseUrlEnvironmentPostProcessorTest` (`3`), `DemoDataInitializerTest` (`2`), `TraceIdFilterTest` (`2`), `ProblemResponseSupportTest` (`6`), `GlobalExceptionHandlerTest` (`7`), `CookieOriginValidationFilterTest` (`3`), `JwtAuthenticationFilterTest` (`1`), `JwtServiceTest` (`4`), `AuthRateLimitFilterTest` (`2`), `AuthControllerTest` (`6`), `AuthServiceTest` (`6`), `UserTest` (`1`), `BookingControllerTest` (`3`), `BookingServiceTest` (`8`), `FlexibleDateTimeParserTest` (`2`), `AdminEventControllerTest` (`1`), `EventControllerTest` (`4`), `EventServiceTest` (`7`), `EventTest` (`3`).

### PostgreSQL 16 Testcontainers Integration Suites (32 tests across 7 classes)
- `FlywaySchemaMigrationIT` (`3`): Verifies `V1`–`V3` schema (`users`, `refresh_tokens`, `events`, `bookings`, `booking_idempotency_keys`, `booking_reference_seq`), PostgreSQL partial unique index `uq_events_active_code`, and `CHECK` constraints.
- `UserRepositoryIT` (`1`): Case-insensitive `LOWER(email)` lookup against `uq_users_email_lower`.
- `EventSearchRepositoryIT` (`19`): Upcoming/soft-delete filtering, combined JPA Specifications, escaped `LIKE` wildcards (`%`, `_`, `\`), midnight/`.999999Z`/`+05:30` timezone boundaries, plus a `16`-case real PostgreSQL query specification matrix (`all-upcoming`, case-insensitive matching, price exact bounds, inclusive dates, negative matches).
- `AuthConcurrencyIT` (`1`): 8 parallel threads racing to rotate the same refresh token -> strictly 1 succeeds, 7 fail with `BadCredentialsException`, and active tokens revoke on reuse.
- `EventBookingConcurrencyIT` (`5`):
  - **Concurrent Oversell Guard**: 12 threads race for 3 seats -> 3 confirmed, 9 rejected (`409`), 0 seats left.
  - **Concurrent Double-Cancel Guard**: 10 threads race to cancel same 4-ticket booking -> 1 succeeds, 9 fail (`409`), seats restored once.
  - **Concurrent Idempotent Retry Storm**: 10 threads submit identical `Idempotency-Key` simultaneously -> 1 booking row created, 9 replays, 2 seats deducted once.
  - **Concurrent `addSeats` + `bookTickets` + Edit-After-Booking + Cancel**: Verifies exact conservation (`totalSeats == seatsAvailable + confirmedTickets`).
  - **High-Throughput Unique Sequence Reference Generation**: 25 concurrent booking threads reserve all 25 seats -> 25 distinct `BK-<YYYY>-<SEQ>-<RAND>` references persisted with `0` seats remaining.
- `EventPulseE2EJourneyIT` (`1`): Full `TestRestTemplate` HTTP journey across auth, RBAC, duplicate event codes, search, `Idempotency-Key` `201`/replay `200`/mismatch `409`, metadata edit vs `409` seat overwrite, summary KPIs, seat addition, cancellation, and soft deletion.
- `MaintenanceCleanupIT` (`2`): Verifies real PostgreSQL deletion of expired `booking_idempotency_keys` and expired/stale-revoked (>24h) `refresh_tokens` via `BookingMaintenanceService` & `AuthMaintenanceService` while preserving recent reuse-theft history and active tokens/keys.

---

## 3. Frontend Test Inventory (`npm run test:coverage` — 324 tests across 11 files)
- `validationMatrix.test.ts` (`251` cases): Exhaustive `it.each` matrices for local `YYYY-MM-DD` start/end-of-day normalization (`2024-02-29` / `2028-02-29` leap days, DST bounds, impossible calendar date rejection such as `2025-02-29`, `2026-04-31`, `2026-99-99`, bare numeric strings), `getSearchFilterValidationError` date/price/NaN matrices across all 7 categories, currency/date/`formatCategoryLabel` formatters, `validatePositiveWholeInteger` bounds/overflow checks, and RFC 7807 `ProblemDetail` `extractApiErrorMessage` priority across HTTP `4xx`/`5xx` statuses and native/non-error values.
- `ModalValidationMatrix.test.tsx` (`50` cases): Interactive React Testing Library & MSW matrix testing `BookTicketsModal` (`13` invalid inputs including `""`, `"0"`, `"-1"`, `"1.5"`, `"2.0"`, `"abc"`, `"11"` + `4` valid quantities + live total computation + `409` error preservation), `AddSeatsModal` (`9` invalid + `4` valid quantities), `EventFormModal` (`10` field/decimal/seat validation checks + edit-mode metadata payload omitting `seatsAvailable`), `PaginationControls` (`4` page-state matrices), and `EventFilterBar` (`4` error & reset flows).
- `Primitives.test.tsx` (`3`), `ErrorBoundary.test.tsx` (`1`), `apiClient.test.ts` (`2`), `eventsApi.test.ts` (`2`), `AuthFlow.test.tsx` (`4`), `EventsDashboardPage.test.tsx` (`5`), `MyBookingsPage.test.tsx` (`2`), `AdminDashboardPage.test.tsx` (`2`), `App.test.tsx` (`2`).

---

## 4. Security, Build & Container Checks
- **Backend Java Compilation (`./mvnw clean verify -B`):** Zero `javac` warnings across 67 main and 33 test files (`--release 21`).
- **Frontend Static Analysis (`npm run build && npm run lint && npm audit --omit=dev`):** `vite build` `336ms` (`2469` modules), `0` `oxlint` warnings/errors across `57` files (`116` rules), `0` production `npm audit` vulnerabilities.
- **Container Hardening & Smoke Verification:** Built `event-pulse-backend:latest` (`249MB`, `uid=100(spring)`) and `event-pulse-frontend:latest` (`76.9MB`, `uid=101(nginx)`) cleanly (`57.7s` via `docker compose build`). Verified `compose.prod.yaml` non-root UIDs, zero published host ports on `postgres`/`backend`, `APP_SEED_ENABLED=false`, `/` `200`, Nginx `404` edge blocking on `/v3/api-docs` and `/actuator/health`, plus `trivy fs` (`0` secrets, `0` Dockerfile misconfigs, `0` npm vulns, and `2` upstream-major-only `spring-webmvc 6.2.19` advisories after pinning Tomcat `10.1.63`, Jackson `2.21.10`, and PostgreSQL `42.7.15`).
- **GitHub Actions CI & Live Vercel + Neon Verification (`v1.2.1`):** GitHub Actions CI run `49303471948` passed all 4 jobs (`security-and-contracts` `52s`, `backend-verify` `1m17s`, `frontend-verify` `40s`, `docker-build-verify` `57s`). Live Vercel deployment (`https://event-pulse-rose.vercel.app`, deployment `dpl_FXshbi45g5bvvneXwNXXT8n5HDBM`, remote container build `1m 37s`, Neon PostgreSQL `18.7`, `Flyway V3`) passed all `18` HTTPS E2E checks (`readiness` warm `0.376s–0.454s` after `15.196s` post-deploy cold start; `register`/`login` `0.44s–0.93s`; `events/list`/`search`/`detail` `0.38s–0.58s`; `bookings/create` `0.515s–0.681s`; idempotent replay `200` `0.412s–0.416s`; `bookings/cancel` + exact seat restoration `0.452s–0.482s`; evil-origin CSRF `403` `0.410s–0.455s`; refresh rotation & logout `0.407s–0.503s`).
