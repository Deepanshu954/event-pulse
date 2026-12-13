# Changelog

All notable changes to **EventPulse** are documented in this file.

## [1.0.0] - 2026-12-13
### Added
- **Backend (Java 21 / Spring Boot 3.5 / PostgreSQL 16)**:
  - JWT access token authentication (15-min TTL) + SHA-256 hashed `HttpOnly; SameSite=Strict` refresh token rotation with reuse theft protection (`POST /api/auth/register`, `/login`, `/refresh`, `/logout`, `GET /api/auth/me`) and `prod` placeholder secret startup guard.
  - Brute-force account lockout (5 attempts) and IP-based `AuthRateLimitFilter` (`429 Too Many Requests` + `Retry-After`).
  - Admin Event CRUD (`POST /api/events`, `PUT /api/events/{id}`, `DELETE /api/events/{id}`, `POST /api/events/{id}/add-seats`, `GET /api/admin/events`) with case-insensitive `eventCode` partial unique index, DTO numeric bounds, overflow guards, and soft delete.
  - Upcoming event listing (`GET /api/events`) and multi-criteria JPA Specifications search (`GET /api/events/search`) backed by PostgreSQL `pg_trgm` GIN indexes (`V2__add_trgm_search_indexes.sql`) and flexible ISO-8601 / `YYYY-MM-DD` date parsing.
  - Concurrent-safe ticket booking (`POST /api/events/{id}/book`) and pre-start owner-only cancellation (`GET /api/bookings/me`, `POST /api/bookings/{id}/cancel`) backed by PostgreSQL `PESSIMISTIC_WRITE` row locks (`SELECT ... FOR UPDATE`).
  - Centralized RFC 7807 `ProblemDetail` error responses with MDC `traceId`, trace-correlated Logback logs, Actuator health probes, custom Micrometer business counters (`eventpulse.bookings.*`, `eventpulse.auth.*`), and OpenAPI/Swagger docs.
- **Frontend (React 19 / TypeScript / Vite 8 / Tailwind CSS v4)**:
  - Zod-validated Login & Register pages with demo quick-fill helpers and `GuestRoute` redirect guard for authenticated sessions.
  - URL-synced Upcoming Events Dashboard with 250ms debounced text/price filters alongside keyword, venue, category, date range, and price range search.
  - Interactive `BookTicketsModal` with live price calculation and disabled states for sold-out/started events.
  - `MyBookingsPage` with summary cards and conditional `CancelBookingModal`.
  - Role-guarded `AdminDashboardPage` for creating, editing, deleting events, and adding seats.
- **DevOps, Cloud Deployment & Quality**:
  - Live production deployment on Vercel Services + Neon Serverless Postgres (`https://event-pulse-rose.vercel.app`) via `vercel.json`, `.vercelignore`, `$PORT` binding, and `DatabaseUrlEnvironmentPostProcessor` (`DATABASE_URL` / `DATABASE_URL_UNPOOLED` -> JDBC + Flyway).
  - `jlink` custom minimal JRE backend image (`248MB`) + unprivileged Nginx frontend (`76.9MB`) with strict Content Security Policy, hardened `compose.yaml` (`read_only`, `cap_drop: [ALL]`, `no-new-privileges`, bounded logs), GitHub Actions CI with `jacoco:check` (`>= 80%`) and `npm audit`, and Testcontainers PostgreSQL integration + concurrency stress suites.
