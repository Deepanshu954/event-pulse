# Changelog

All notable changes to **EventPulse** are documented in this file.

## [1.0.0] - 2026-12-12
### Added
- **Backend (Java 21 / Spring Boot 3.5 / PostgreSQL 16)**:
  - JWT access token authentication (15-min TTL) + SHA-256 hashed `HttpOnly; SameSite=Strict` refresh token rotation with reuse theft protection (`POST /api/auth/register`, `/login`, `/refresh`, `/logout`, `GET /api/auth/me`).
  - Brute-force account lockout (5 attempts) and IP-based `AuthRateLimitFilter` (`429 Too Many Requests` + `Retry-After`).
  - Admin Event CRUD (`POST /api/events`, `PUT /api/events/{id}`, `DELETE /api/events/{id}`, `POST /api/events/{id}/add-seats`, `GET /api/admin/events`) with case-insensitive `eventCode` partial unique index and soft delete.
  - Upcoming event listing (`GET /api/events`) and multi-criteria JPA Specifications search (`GET /api/events/search`).
  - Concurrent-safe ticket booking (`POST /api/events/{id}/book`) and pre-start owner-only cancellation (`GET /api/bookings/me`, `POST /api/bookings/{id}/cancel`) backed by PostgreSQL `PESSIMISTIC_WRITE` row locks (`SELECT ... FOR UPDATE`).
  - Centralized RFC 7807 `ProblemDetail` error responses with MDC `traceId`, Actuator health probes, Prometheus metrics, and OpenAPI/Swagger docs.
- **Frontend (React 19 / TypeScript / Vite 8 / Tailwind CSS v4)**:
  - Zod-validated Login & Register pages with demo quick-fill helpers.
  - URL-synced Upcoming Events Dashboard with keyword, venue, category, date range, and price range filters.
  - Interactive `BookTicketsModal` with live price calculation and disabled states for sold-out/started events.
  - `MyBookingsPage` with summary cards and conditional `CancelBookingModal`.
  - Role-guarded `AdminDashboardPage` for creating, editing, deleting events, and adding seats.
- **DevOps & Quality**:
  - Multi-stage non-root Dockerfiles, `compose.yaml`, GitHub Actions CI (`.github/workflows/ci.yml`), and Testcontainers PostgreSQL integration + concurrency stress suites.
