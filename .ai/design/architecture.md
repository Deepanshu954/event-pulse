# Architecture Design: EventPulse

## 1. Architectural Style
**Modular Monolith (Package-by-Feature)** built on Java 21 + Spring Boot 3.5 and PostgreSQL 16, paired with a React 19 + TypeScript + Vite SPA served via unprivileged Nginx in production.

### Why Modular Monolith?
- **Strong ACID Consistency**: Ticket booking and cancellation require atomic updates across `events.seats_available` and `bookings`. Keeping `event` and `booking` inside one transactional boundary backed by PostgreSQL row locks eliminates overselling and distributed split-brain bugs.
- **Clear Bounded Contexts**: Packages are organized strictly by feature (`auth`, `event`, `booking`, `common`) with unidirectional dependencies (`booking -> event`, `booking -> auth`, `event -> common`, `auth -> common`), preventing circular coupling.
- **Pragmatic Operations**: Single backend container + PostgreSQL container + Nginx frontend container — zero unnecessary moving parts, fast cold start, easy reviewer verification.

---

## 2. System Topology

```mermaid
flowchart TD
    Browser["User / Admin Browser (React 19 + Vite SPA)"]
    Nginx["Nginx Reverse Proxy (:3000 / :8080 internal)"]
    API["Spring Boot 3.5 API (:8080)"]
    PG[("PostgreSQL 16 (ACID + Row Locks)")]
    Actuator["Actuator & Prometheus Metrics"]

    Browser -->|"HTTPS / Static Assets"| Nginx
    Browser -->|"REST /api/* (JWT Bearer + Refresh Cookie)"| Nginx
    Nginx -->|"/api/* & /swagger-ui/*"| API
    API -->|"HikariCP JDBC + Flyway"| PG
    API -->|"Exposes /actuator/health & /actuator/prometheus"| Actuator
```

---

## 3. Backend Package Structure (Package-by-Feature)

```text
backend/src/main/java/com/eventpulse/
├── EventPulseApplication.java
├── common/
│   ├── config/
│   │   ├── ClockConfig.java              # UTC Clock bean for deterministic time testing
│   │   ├── OpenApiConfig.java            # springdoc OpenAPI 3 + Bearer JWT scheme
│   │   └── DemoDataInitializer.java      # Idempotent seed data (gated by app.seed.enabled)
│   ├── domain/
│   │   └── BaseEntity.java               # UUID PK, createdAt, updatedAt, @Version
│   ├── exception/
│   │   ├── BusinessConflictException.java
│   │   ├── ForbiddenOperationException.java
│   │   ├── GlobalExceptionHandler.java   # @RestControllerAdvice -> RFC 7807 ProblemDetail
│   │   └── ResourceNotFoundException.java
│   └── web/
│       └── TraceIdFilter.java            # MDC traceId propagation for logs & ProblemDetail
└── modules/
    ├── auth/
    │   ├── controller/AuthController.java
    │   ├── domain/{User.java, Role.java, RefreshToken.java}
    │   ├── dto/{RegisterRequest.java, LoginRequest.java, AuthResponse.java, UserSummaryResponse.java}
    │   ├── repository/{UserRepository.java, RefreshTokenRepository.java}
    │   ├── security/{JwtService.java, JwtAuthenticationFilter.java, SecurityConfig.java, AuthRateLimitFilter.java, AuthenticatedUser.java}
    │   └── service/AuthService.java
    ├── event/
    │   ├── controller/{EventController.java, AdminEventController.java}
    │   ├── domain/{Event.java, EventCategory.java}
    │   ├── dto/{CreateEventRequest.java, UpdateEventRequest.java, AddSeatsRequest.java, EventResponse.java, EventSearchCriteria.java}
    │   ├── mapper/EventMapper.java
    │   ├── repository/{EventRepository.java, EventSpecifications.java}
    │   └── service/EventService.java
    └── booking/
        ├── controller/BookingController.java
        ├── domain/{Booking.java, BookingStatus.java}
        ├── dto/{BookTicketsRequest.java, BookingResponse.java}
        ├── mapper/BookingMapper.java
        ├── repository/BookingRepository.java
        └── service/BookingService.java
```

---

## 4. Concurrency Sequence: Atomic Ticket Booking

```mermaid
sequenceDiagram
    actor U1 as User A (2 tickets)
    actor U2 as User B (2 tickets)
    participant C as BookingController
    participant S as BookingService (@Transactional)
    participant DB as PostgreSQL (events & bookings)

    Note over DB: Event E has seats_available = 3
    U1->>C: POST /api/events/{id}/book {tickets: 2}
    U2->>C: POST /api/events/{id}/book {tickets: 2}

    C->>S: bookTickets(U1, id, 2)
    S->>DB: SELECT * FROM events WHERE id = :id AND deleted_at IS NULL FOR UPDATE
    Note over DB: Row lock acquired by Tx1 (lock timeout 3000ms)
    C->>S: bookTickets(U2, id, 2)
    S->>DB: SELECT * FROM events WHERE id = :id ... FOR UPDATE (blocks waiting for Tx1)

    S->>S: Check not past event & seats_available (3) >= 2
    S->>DB: UPDATE events SET seats_available = 1; INSERT INTO bookings (status=CONFIRMED)
    S-->>C: Commit Tx1 (Lock released)
    C-->>U1: 201 Created (BookingResponse)

    Note over DB: Tx2 acquires lock and sees updated seats_available = 1
    S->>S: Check seats_available (1) >= 2 -> FAILS!
    S-->>C: Rollback Tx2 -> BusinessConflictException
    C-->>U2: 409 Conflict (RFC 7807 ProblemDetail: Only 1 seat remaining)
```

---

## 5. Frontend Structure (`frontend/src/`)

```text
frontend/src/
├── app/
│   ├── App.tsx                  # QueryClientProvider, Router, ErrorBoundary, Toaster
│   └── routes.tsx               # React.lazy code-split pages + ProtectedRoute/AdminRoute
├── components/
│   ├── layout/{Navbar.tsx, AppShell.tsx}
│   ├── feedback/{ErrorBanner.tsx, PageSkeleton.tsx, EmptyState.tsx}
│   └── ui/{Button.tsx, Card.tsx, Badge.tsx, Input.tsx, Modal.tsx, Select.tsx}
├── features/
│   ├── auth/
│   │   ├── api/authApi.ts
│   │   ├── components/{LoginForm.tsx, RegisterForm.tsx}
│   │   ├── pages/{LoginPage.tsx, RegisterPage.tsx}
│   │   ├── store/useAuthStore.ts
│   │   └── types/auth.ts
│   ├── events/
│   │   ├── api/eventsApi.ts
│   │   ├── components/{EventCard.tsx, EventFilterBar.tsx, BookTicketsModal.tsx}
│   │   ├── hooks/{useEventsQuery.ts, useBookTicketsMutation.ts}
│   │   ├── pages/EventsDashboardPage.tsx
│   │   └── types/event.ts
│   ├── bookings/
│   │   ├── api/bookingsApi.ts
│   │   ├── components/{BookingCard.tsx, CancelBookingModal.tsx}
│   │   ├── hooks/{useMyBookingsQuery.ts, useCancelBookingMutation.ts}
│   │   ├── pages/MyBookingsPage.tsx
│   │   └── types/booking.ts
│   └── admin/
│       ├── api/adminEventsApi.ts
│       ├── components/{EventFormModal.tsx, AddSeatsModal.tsx, DeleteEventModal.tsx, AdminEventTable.tsx}
│       ├── hooks/useAdminEvents.ts
│       └── pages/AdminDashboardPage.tsx
├── lib/
│   ├── apiClient.ts             # Axios instance, Bearer injection, 401 refresh mutex, ProblemDetail parser
│   ├── formatters.ts            # Currency, date/time, countdown helpers
│   └── utils.ts                 # cn() Tailwind class helper
└── main.tsx
```
