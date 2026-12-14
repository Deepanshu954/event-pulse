# EventPulse Architecture (`docs/ARCHITECTURE.md`)

## 1. High-Level Deployment Topology

```mermaid
flowchart TD
    Browser["React 19 + TypeScript SPA"] -->|"HTTPS / HTTP :3000 -> :8080"| Nginx["Unprivileged Nginx Reverse Proxy (read-only rootfs)"]
    Nginx -->|"/api/* (X-Forwarded-For = $remote_addr)"| App["Spring Boot 3.5 Modular Monolith (:8080, non-root, read-only rootfs)"]
    App -->|"HikariCP + Flyway V1..V3 + SELECT FOR UPDATE"| DB[("PostgreSQL 16")]
    App -->|"/actuator/health, /actuator/prometheus"| Obs["Spring Boot Actuator & Micrometer"]
```

## 2. Backend Modular Monolith Dependency DAG

```mermaid
flowchart LR
    Common["common (BaseEntity, GlobalExceptionHandler, TraceIdFilter, PageResponse, Config)"]
    Auth["modules.auth (JWT, CookieOriginValidationFilter, AuthRateLimitFilter, RefreshToken)"]
    Event["modules.event (Event CRUD, AddSeats, EventSpecifications, Summary)"]
    Booking["modules.booking (Atomic Book, IdempotencyKey, Cancel, Summary)"]

    Auth --> Common
    Event --> Common
    Booking --> Common
    Booking --> Auth
    Booking --> Event
```

Dependency direction is strictly acyclic (`booking -> event`, `booking -> auth`, all modules -> `common`). No circular dependencies exist between feature modules.

## 3. HTTP Security & Filter Chain Flow

```mermaid
sequenceDiagram
    participant C as Client / Browser
    participant T as Tomcat RemoteIpValve (native)
    participant Trace as TraceIdFilter
    participant Cors as Spring CorsFilter
    participant Origin as CookieOriginValidationFilter
    participant Rate as AuthRateLimitFilter
    participant Jwt as JwtAuthenticationFilter
    participant Ctrl as REST Controller

    C->>T: HTTP Request (+ X-Forwarded-For if internal proxy)
    T->>Trace: Request with validated remoteAddr
    Trace->>Cors: Assign/propagate X-Trace-Id in MDC
    Cors->>Origin: Enforce explicit allowedOrigins
    Origin->>Rate: Block cross-site POST /refresh & /logout (403)
    Rate->>Jwt: Enforce per-IP fixed window on /login, /register, /refresh (429)
    Jwt->>Ctrl: Populate SecurityContext from Bearer JWT
```

## 4. Concurrency & Locking Order

All multi-row write transactions obey strict lock ordering to prevent deadlocks:
- **Booking Creation (`bookTicketsIdempotent`)**: Acquire `PESSIMISTIC_WRITE` lock on `events(id)` (3,000ms timeout) -> re-check `booking_idempotency_keys(user_id, idempotency_key)` -> `event.reserveSeats` -> persist `bookings` + `booking_idempotency_keys`.
- **Booking Cancellation (`cancelBooking`)**: Acquire `PESSIMISTIC_WRITE` lock on `bookings(id)` (fetching `user`, `event`) -> verify owner -> acquire `PESSIMISTIC_WRITE` lock on `events(id)` -> `booking.cancel` -> `event.releaseSeats`.
- **Refresh Rotation (`refresh`)**: Acquire `PESSIMISTIC_WRITE` lock on `refresh_tokens(token_hash)` (3,000ms timeout) -> detect reuse (`isRevoked`) & revoke all user tokens or rotate token cleanly.
- **Event Metadata / Capacity (`updateEvent`, `addSeats`, `deleteEvent`)**: Acquire `PESSIMISTIC_WRITE` lock on `events(id)` before state mutation.
