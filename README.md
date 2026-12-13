# EventPulse — Event Ticket Booking System

A full-stack, concurrency-safe **Event Ticket Booking System** crafted with **Java 21, Spring Boot 3.5, PostgreSQL 16, React 19, TypeScript, and Tailwind CSS v4** following strict **Test-Driven Development (Red → Green → Refactor)** and **Software Craftsmanship** principles.

---

## Live Deployment (Vercel Services + Neon Postgres)

- **Live Web App:** https://event-pulse-rose.vercel.app
- **Interactive Swagger UI:** https://event-pulse-rose.vercel.app/swagger-ui/index.html
- **Readiness Health Probe:** https://event-pulse-rose.vercel.app/actuator/health/readiness
- **CI Pipeline (GitHub Actions):** https://github.com/Deepanshu954/event-pulse/actions

**Demo Accounts (pre-seeded in live cloud demo & local `dev`):**
- **Attendee (`USER`):** `attendee@eventpulse.dev` / `AttendeePass123!`
- **Admin (`ADMIN`):** `admin@eventpulse.dev` / `AdminPass123!`

> Note: On cold start after idle periods on Vercel Hobby + Neon Serverless Postgres, the first API request wakes the JVM container & Postgres compute (~10–20s), after which requests respond immediately.

---

## Architecture & Core Features

```mermaid
flowchart TD
    Browser["React 19 + Vite SPA"] -->|"/api/* (JWT Bearer + Refresh Cookie)"| Nginx["Unprivileged Nginx Proxy"]
    Nginx -->|"Proxied REST"| API["Spring Boot 3.5 Modular Monolith (:8080)"]
    API -->|"HikariCP + Flyway + Row Locks"| DB[("PostgreSQL 16")]
    API -->|"/actuator/health & /prometheus"| Obs["Actuator & Micrometer"]
```

- **Authentication & Security**: User registration (`ROLE_USER` enforced) & login, HS256 JWT access tokens (`15m`), rotated SHA-256 hashed `HttpOnly; SameSite=Strict` refresh cookies with reuse detection, 5-attempt account lockout (`423 Locked`), IP rate limiting (`429 Too Many Requests`), and strict security headers (`CSP`, `HSTS`, `nosniff`, `X-Frame-Options: DENY`).
- **Event Management & Search**: Admin CRUD (`POST`, `PUT`, `DELETE`, `add-seats`), case-insensitive `eventCode` uniqueness enforced via service checks + PostgreSQL partial unique index (`WHERE deleted_at IS NULL`), soft deletion preserving historical bookings, PostgreSQL `pg_trgm` GIN indexes for fast substring search, and multi-criteria search (`name`, `venue`, `category`, `dateFrom`/`startDate`, `dateTo`/`endDate` supporting ISO-8601 or `YYYY-MM-DD`, `minPrice`, `maxPrice`).
- **Concurrency-Safe Booking & Cancellation**: PostgreSQL `PESSIMISTIC_WRITE` row locks (`SELECT ... FOR UPDATE` with `3000ms` timeout), whole-integer ticket validation (`accept-float-as-int: false`), price snapshotting (`totalPrice = unitPrice * tickets`), past-event blocking, owner-only pre-start cancellation returning seats atomically, custom Micrometer business counters (`eventpulse.bookings.*`, `eventpulse.auth.*`), and RFC 7807 `ProblemDetail` error handling.

---

## Tech Stack

| Layer | Technologies |
|---|---|
| **Backend** | Java 21 (bytecode target), Spring Boot 3.5.16, Spring Security, Spring Data JPA, Flyway, `jjwt` 0.12.6, `springdoc-openapi` 2.8.8 |
| **Database** | PostgreSQL 16 (Docker & Testcontainers `@ServiceConnection`) |
| **Frontend** | React 19, TypeScript 7, Vite 8, Tailwind CSS v4, TanStack Query, Zustand, React Hook Form, Zod, Lucide React |
| **Testing** | JUnit 5, Mockito, AssertJ, `@WebMvcTest`, Testcontainers PostgreSQL, Vitest, React Testing Library, MSW 3, Playwright |
| **DevOps** | Multi-stage non-root Dockerfiles, Docker Compose v2, GitHub Actions CI, Actuator + Prometheus metrics |

---

## Quick Start

### Option 1: Docker Compose (Recommended)

```bash
cp .env.example .env
docker compose up --build -d
```

- **Frontend App:** `http://localhost:3000` (or `$FRONTEND_PORT` if customized in `.env`)
- **Backend API:** `http://localhost:8080`
- **Swagger UI (dev):** `http://localhost:8080/swagger-ui/index.html`
- **Health Probe:** `http://localhost:8080/actuator/health`

**Seeded Local Demo Accounts (`APP_SEED_ENABLED=true` in `dev`):**
- **Attendee (`USER`):** `attendee@eventpulse.dev` / `AttendeePass123!`
- **Admin (`ADMIN`):** `admin@eventpulse.dev` / `AdminPass123!`

### Option 2: Run Backend & Frontend Locally (Development)

1. Start PostgreSQL 16 (or run `docker compose up -d postgres`):
   ```bash
   cd backend
   ./mvnw spring-boot:run
   ```
2. Start the Vite frontend dev server (proxies `/api` to `localhost:8080`):
   ```bash
   cd frontend
   npm install
   npm run dev
   ```
   Open `http://localhost:5173`.

---

## Running Tests & Test Report

Full verification details and coverage breakdowns are recorded in [`docs/TEST_REPORT.md`](docs/TEST_REPORT.md).

```bash
# Backend unit, controller slice, and Testcontainers PostgreSQL integration tests (+ JaCoCo)
cd backend && ./mvnw verify

# Frontend type-check, production build, oxlint, and Vitest + coverage
cd frontend && npm run build && npm run lint && npm run test:coverage
```

**Observed Results (latest run):**
- **Backend Unit & Slice (`./mvnw verify -B`):** `56 passed, 0 failed, 0 skipped` (**88.1%** line coverage; enforced `>= 80%` JaCoCo gate)
- **Backend Testcontainers IT (`./mvnw verify -B`):** `9 passed, 0 failed, 0 skipped` (includes 12-thread concurrent booking stress test & 10-thread concurrent cancel guard against PostgreSQL 16)
- **Frontend (`npm run test:coverage`):** `16 passed, 0 failed, 0 skipped` (**82.67%** line coverage, 0 `oxlint` warnings, `0` production `npm audit` vulnerabilities)
- **Containers & Live Production E2E (`https://event-pulse-rose.vercel.app` & Docker Compose):** `jlink` backend (`248MB`) + hardened Nginx frontend (`76.9MB`) + live Vercel Services/Neon deployment verified end-to-end via REST API & headless Chromium Playwright (`0` console/CSP/page/5xx errors).

---

## Screenshots

### 1. Sign In (with Demo Quick Fill)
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

## My AI Usage

### AI Tools Used
- **Antigravity (powered by Gemini)**: Used as an AI engineering partner across architecture planning, test-first implementation, browser verification, and documentation.

### How AI Was Used
1. **Requirements Analysis & Design Blueprints**: Analyzed the assessment specification and produced modular monolith architecture diagrams, PostgreSQL partial-index schema design, OpenAPI 3.1 contracts (`openapi.yaml`), Architecture Decision Records (`docs/adr/`), and visual design specifications (`DESIGN.md`).
2. **Strict TDD (Red → Green → Refactor)**: Wrote failing unit, `@WebMvcTest`, and PostgreSQL Testcontainers tests before implementing each backend slice (`GlobalExceptionHandler`, `Auth`, `Event`, `Booking`), verifying real test failures before committing green implementations with `Co-authored-by` trailers.
3. **Frontend Implementation & Verification**: Built the React 19 + TypeScript + Tailwind CSS v4 SPA with Vitest + MSW integration tests, followed by live Playwright verification against the containerized stack.
4. **Edge-Case & Security Catching**: AI-assisted testing uncovered and resolved real subtle bugs—such as Jackson silently truncating decimal ticket inputs (`2.5 -> 2`) unless `accept-float-as-int: false` is configured, `AuthRateLimitFilter` trusting client-spoofable `X-Forwarded-For` headers, and a React Router logout redirect race condition when switching from Attendee to Admin sessions.

### Reflection on Workflow Impact
Using AI inside a disciplined TDD + verification loop accelerated boilerplate and test matrix creation while keeping architectural invariants grounded in real compiler, Testcontainers PostgreSQL, and browser feedback. Every AI-generated change was verified by automated assertions rather than accepted on trust. Raw, unedited session transcripts are preserved in [`prompts/`](prompts/).

---

## Additional Documentation
- [OpenAPI 3.1 Contract](openapi.yaml)
- [API Endpoint Reference](docs/API.md)
- [Test & Coverage Report](docs/TEST_REPORT.md)
- [Architecture Decision Records](docs/adr/)
- [Contributing Guide](CONTRIBUTING.md) · [Changelog](CHANGELOG.md) · [MIT License](LICENSE)
