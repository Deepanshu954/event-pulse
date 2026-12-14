# EventPulse — Event Ticket Booking System

A full-stack, concurrency-safe **Event Ticket Booking System** engineered with **Java 21, Spring Boot 3.5, PostgreSQL 16, React 19, TypeScript, and Tailwind CSS v4** as a hardened modular monolith with database-enforced invariants and comprehensive automated test coverage.

---

## Architecture & Core Features

```mermaid
flowchart TD
    Browser["React 19 + Vite SPA"] -->|"/api/* (Bearer JWT + Strict Origin Refresh Cookie)"| Nginx["Unprivileged Nginx Proxy (read-only rootfs)"]
    Nginx -->|"Proxied REST (X-Forwarded-For: $remote_addr)"| API["Spring Boot 3.5 Modular Monolith (:8080, non-root, read-only rootfs)"]
    API -->|"HikariCP + Flyway V1..V3 + SELECT FOR UPDATE"| DB[("PostgreSQL 16")]
    API -->|"/actuator/health & /prometheus"| Obs["Actuator & Micrometer"]
```

Detailed architecture diagrams (dependency DAG, security filter chain, and lock ordering) live in [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md). Full code review findings and verification evidence are documented in [`docs/ENGINEERING_AUDIT.md`](docs/ENGINEERING_AUDIT.md).

- **Authentication & Security**: User registration (`ROLE_USER` enforced) & login, HS256 JWT access tokens (`15m`), pessimistic-locked rotation of SHA-256 hashed `HttpOnly; SameSite=Strict` refresh cookies with reuse theft detection, `CookieOriginValidationFilter` (`Sec-Fetch-Site` / `Origin` / `Referer` enforcement), 5-attempt account lockout (`423 Locked`), bounded in-memory IP rate limiting behind Tomcat `RemoteIpValve` (`native`), fail-fast production config validation (`ProductionConfigurationValidator` + Shannon entropy JWT check), and strict security headers (`CSP`, `HSTS`, `nosniff`, `X-Frame-Options: DENY`).
- **Event Management & Search**: Admin CRUD (`POST`, `PUT`, `DELETE`, `add-seats`, server-wide `GET /api/admin/events/summary`), metadata-only edits separated from seat inventory increases, case-insensitive `eventCode` uniqueness via PostgreSQL partial unique index (`WHERE deleted_at IS NULL`), soft deletion preserving historical bookings, PostgreSQL `pg_trgm` GIN indexes + escaped `LIKE` wildcard filtering (`%`, `_`, `\`), and flexible ISO-8601 / local `YYYY-MM-DD` range search.
- **Concurrency-Safe Booking & Cancellation**: PostgreSQL `PESSIMISTIC_WRITE` row locks (`SELECT ... FOR UPDATE`, `3000ms` timeout), sequence-backed collision-free references (`BK-<YYYY>-<BASE36SEQ>-<RAND>`), database-backed `Idempotency-Key` deduplication (`booking_idempotency_keys`), whole-integer ticket validation (`accept-float-as-int: false` + raw-string Zod/UI forms), price snapshotting, owner-only pre-start cancellation, server-wide `GET /api/bookings/me/summary`, and RFC 7807 `ProblemDetail` error responses with `traceId`.

---

## Tech Stack

| Layer | Technologies |
|---|---|
| **Backend** | Java 21 (bytecode target), Spring Boot 3.5.16, Spring Security, Spring Data JPA, Flyway (`V1`–`V3`), `jjwt` 0.12.6, `springdoc-openapi` 2.8.8 |
| **Database** | PostgreSQL 16 (`pg_trgm`, partial unique indexes, `CHECK` constraints, `booking_reference_seq`) |
| **Frontend** | React 19, TypeScript 7, Vite 8, Tailwind CSS v4, TanStack Query, Zustand, React Hook Form, Zod, Lucide React |
| **Testing** | JUnit 5, Mockito, AssertJ, `@WebMvcTest`, Testcontainers PostgreSQL, Vitest, React Testing Library, MSW 3 |
| **DevOps** | Non-root `jlink` JRE backend (`249MB`) + unprivileged Nginx (`76.9MB`), Docker Compose (`compose.yaml` + `compose.prod.yaml`), GitHub Actions CI |

---

## Quick Start

### Option 1: Docker Compose (Local Development)

```bash
cp .env.example .env
# Edit .env with local passwords / secrets
docker compose up --build -d --wait
```

- **Frontend App:** `http://localhost:3000` (or `$FRONTEND_PORT`)
- **Backend API (loopback-bound):** `http://127.0.0.1:8080`
- **Swagger UI (dev):** `http://127.0.0.1:8080/swagger-ui/index.html`
- **Health Probe:** `http://127.0.0.1:8080/actuator/health/readiness`

For production-style deployment exposing only the reverse proxy ingress and requiring explicit secrets with seeding disabled:

```bash
docker compose -f compose.yaml -f compose.prod.yaml up -d --wait
```

> **Demo Credentials & Sandbox Isolation:** Seeded demo credentials (`APP_SEED_ENABLED=true`) are restricted exclusively to local `dev` environments or isolated showcase sandboxes containing no real customer data. `ProductionConfigurationValidator` fails startup immediately if `app.seed.enabled=true` is set alongside the `prod` profile, and demo quick-fill UI buttons are excluded from production frontend builds unless `VITE_ENABLE_DEMO_LOGIN=true` is explicitly configured.

### Option 2: Run Backend & Frontend Locally

1. Start PostgreSQL 16 (or `docker compose up -d postgres`):
   ```bash
   cd backend && ./mvnw spring-boot:run
   ```
2. Start the Vite dev server (proxies `/api` to `localhost:8080`):
   ```bash
   cd frontend && npm ci && npm run dev
   ```
   Open `http://localhost:5173`.

---

## Running Tests & Verification Results

Full test inventories and execution details are recorded in [`docs/TEST_REPORT.md`](docs/TEST_REPORT.md).

```bash
# Backend unit, controller slice, and Testcontainers PostgreSQL integration tests (+ JaCoCo >= 80% check)
cd backend && ./mvnw clean verify -B

# Frontend TypeScript build, oxlint, Vitest + coverage thresholds, and dependency audit
cd frontend && npm ci && npm run build && npm run lint && npm run test:coverage && npm audit --omit=dev
```

**Verified Results (`v1.2.1`, 2026-12-14 — 1,251 Automated Tests + Live Container Checks):**
- **Backend Unit, Combinatorial Matrix & Slice (`./mvnw clean verify -B`):** `895 passed, 0 failed, 0 skipped` (**88.93%** line coverage, **89.12%** instruction coverage, **75.90%** branch coverage; JaCoCo `>= 80%` check passed)
- **Backend Testcontainers PostgreSQL IT (`./mvnw clean verify -B`):** `32 passed, 0 failed, 0 skipped` (includes concurrent booking & 25-thread sequence reference stress test, double-cancel, idempotency retry storm, concurrent refresh-token race, 16-case PostgreSQL search query matrix, edit-after-booking conservation, and scheduled token/idempotency maintenance cleanup)
- **Frontend (`npm run build && npm run lint && npm run test:coverage && npm audit --omit=dev`):** `324 passed, 0 failed, 0 skipped` across `11` Vitest files (**88.77%** lines, **87.10%** statements, **84.54%** functions, **82.39%** branches; `0` oxlint warnings/errors across `57` files; `0` production `npm audit` vulnerabilities)
- **Docker Compose & GitHub Actions CI (`v1.2.1`):** `event-pulse-backend:latest` (`249MB`, `uid=100(spring)`) + `event-pulse-frontend:latest` (`76.9MB`, `uid=101(nginx)`) built cleanly (`57.7s`); verified non-root UIDs, `APP_SEED_ENABLED=false`, Nginx `404` edge rules on `/v3/api-docs` & `/actuator/health`, and 4/4 passing jobs in GitHub Actions CI run `49303471948` (`security-and-contracts` with `trivy-action@v0.36.0`, `backend-verify`, `frontend-verify`, `docker-build-verify`).
- **Live Cloud Deployment (`https://event-pulse-rose.vercel.app`):** Verified `18/18` HTTPS E2E checks on Vercel Services + Neon PostgreSQL `18.7` (`Flyway V3`, deployment `dpl_FXshbi45g5bvvneXwNXXT8n5HDBM`), including cold readiness (`15.196s`), warm API steps (`0.376s–0.928s`), atomic booking + `Idempotency-Key` replay, cancellation seat restoration, `Origin` CSRF `403` enforcement, refresh rotation, and logout (`Chrome DevTools` interactive browser check remains blocked by missing local remote debugging port).

---

## Screenshots

### 1. Sign In
![EventPulse Login](docs/screenshots/01-login.png)

### 2. Upcoming Events Dashboard & Multi-Criteria Search
![Upcoming Events Dashboard](docs/screenshots/02-events-dashboard.png)

### 3. Atomic Ticket Booking Modal
![Book Tickets Modal](docs/screenshots/03-book-tickets-modal.png)

### 4. My Bookings & Pre-Event Cancellation
![My Bookings Page](docs/screenshots/04-my-bookings.png)

### 5. Admin Event Management Console
![Admin Console](docs/screenshots/05-admin-console.png)

---

## Documentation Index
- [Engineering Audit Report (`docs/ENGINEERING_AUDIT.md`)](docs/ENGINEERING_AUDIT.md)
- [Architecture Overview & Diagrams (`docs/ARCHITECTURE.md`)](docs/ARCHITECTURE.md)
- [OpenAPI 3.1 Contract (`openapi.yaml`)](openapi.yaml)
- [API Endpoint Reference (`docs/API.md`)](docs/API.md)
- [Test & Coverage Report (`docs/TEST_REPORT.md`)](docs/TEST_REPORT.md)
- [Architecture Decision Records (`docs/adr/`)](docs/adr/)
- [Visual Design System (`DESIGN.md`)](DESIGN.md)
- [Contributing Guide (`CONTRIBUTING.md`)](CONTRIBUTING.md) · [Changelog (`CHANGELOG.md`)](CHANGELOG.md) · [MIT License](LICENSE)
