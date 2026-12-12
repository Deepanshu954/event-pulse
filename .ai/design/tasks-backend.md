# Backend Tasks (`backend/` — Java 21 / Spring Boot 3.5 / TDD)

Every task MUST follow **Red (failing test commit) -> Green (implementation commit) -> Refactor (optional cleanup commit)** with `Co-authored-by:` trailers.

- [x] **B1: Project Scaffold, PostgreSQL Testcontainers Base & RFC 7807 Error Foundation**
  - Create Maven wrapper (`./mvnw`), `pom.xml` (Spring Boot 3.5.16, Web, JPA, Security, Validation, Actuator, Prometheus, Flyway, PostgreSQL, springdoc-openapi, jjwt 0.12.6, Testcontainers, JaCoCo, ByteBuddy 1.18.17), `application.yml`, `application-dev.yml`, `application-test.yml`.
  - Add `BaseEntity`, `ClockConfig`, `TraceIdFilter`, domain exceptions (`ResourceNotFoundException`, `BusinessConflictException`, `ForbiddenOperationException`), and `GlobalExceptionHandler` (`@RestControllerAdvice` RFC 7807 `ProblemDetail`).
  - Write `EventPulseApplicationTests` + `GlobalExceptionHandlerTest` verifying context load with PostgreSQL Testcontainers & ProblemDetail format.

- [ ] **B2: Flyway Schema Migration (`V1__init_schema.sql`) & Schema Integrity Verification**
  - Write `V1__init_schema.sql` defining `users`, `refresh_tokens`, `events`, `bookings`, partial unique indexes (`uq_users_email_lower`, `uq_events_active_code`), search composite indexes, and `CHECK` constraints.
  - Verify via `@SpringBootTest` / Testcontainers PostgreSQL schema validation (`ddl-auto: validate`).

- [ ] **B3: Auth Module — Entities, Repositories, JWT & Security Filter Chain**
  - **Red**: Unit tests for `JwtService` (claims, expiry, invalid/tampered token rejection) & `UserRepository` test.
  - **Green**: Implement `User`, `Role`, `RefreshToken`, `UserRepository`, `RefreshTokenRepository`, `AuthenticatedUser`, `JwtService`, `JwtAuthenticationFilter`, `AuthRateLimitFilter`, `SecurityConfig` (BCrypt strength 12, strict CORS, CSP/HSTS/nosniff/DENY headers, `/actuator/health/**` open, `/actuator/prometheus` admin-only).

- [ ] **B4: Auth Module — Register, Login, Refresh, Logout, Lockout & `/api/auth/me`**
  - **Red**: Unit tests (`AuthServiceTest`) covering duplicate email (`409`), role forced to `USER`, bad credentials (`401` uniform), 5-attempt lockout (`423`/`429`), refresh rotation & reuse theft revocation; `@WebMvcTest` (`AuthControllerTest`) covering validation `400` and cookie headers.
  - **Green**: Implement `AuthService`, `AuthController`, DTO records (`RegisterRequest`, `LoginRequest`, `AuthResponse`, `UserSummaryResponse`).
  - **Refactor**: Extract cookie builder & token hashing helpers cleanly.

- [ ] **B5: Event Module — Domain Entity, Repository, Mapper & Admin CRUD (`POST`, `PUT`, `DELETE`, `add-seats`)**
  - **Red**: Unit tests (`EventServiceTest`) covering unique `eventCode` enforcement (case-insensitive) on create & update (`409`), `add-seats` positive validation & capacity increment, soft-delete (`deletedAt`) behavior, past-date rejection on creation; `@WebMvcTest` (`EventControllerTest`) verifying `ADMIN` RBAC (`403` for `USER`, `401` unauthenticated).
  - **Green**: Implement `Event`, `EventCategory`, `EventRepository` (with `PESSIMISTIC_WRITE` lock method & lock timeout hint), `EventMapper`, `EventService`, `EventController`, `AdminEventController`, and DTOs.
  - **Refactor**: Clean domain mutation methods (`reserveSeats`, `releaseSeats`, `addSeats`, `markDeleted`).

- [ ] **B6: Event Module — Upcoming Listing (`GET /api/events`) & Multi-Criteria Search (`GET /api/events/search`)**
  - **Red**: `@DataJpaTest`/Testcontainers specification tests + `EventServiceTest` + `EventControllerTest` verifying upcoming-only filtering (`eventDateTime > now(clock)`), soft-deleted exclusion, and combined search filters (`name`, `venue`, `category`, `dateFrom`, `dateTo`, `minPrice`, `maxPrice`, invalid range validation).
  - **Green**: Implement `EventSpecifications`, search criteria DTO, pagination & sorting defaults.

- [ ] **B7: Booking Module — Atomic Ticket Booking (`POST /api/events/{id}/book`)**
  - **Red**: Unit tests (`BookingServiceTest`) covering valid booking (`totalPrice = unitPrice * tickets`), exact remaining seats boundary, `tickets < 1` (`400`), `tickets > seatsAvailable` (`409`, seats unchanged), booking past event (`409`), booking soft-deleted/missing event (`404`); `@WebMvcTest` (`BookingControllerTest`) rejecting decimal/non-integer/missing `tickets`.
  - **Green**: Implement `Booking`, `BookingStatus`, `BookingRepository` (`JOIN FETCH` queries), `BookingMapper`, `BookingService`, `BookingController`, `BookTicketsRequest`, `BookingResponse`.

- [ ] **B8: Booking Module — User Bookings Ledger (`GET /api/bookings/me`) & Cancellation (`POST /api/bookings/{id}/cancel`)**
  - **Red**: Unit tests + `@WebMvcTest` covering `GET /api/bookings/me` isolation (only current user's bookings), valid cancellation returning seats atomically to `Event`, ownership violation (`403` when user B cancels user A's booking), post-start cancellation rejection (`409`), double-cancellation rejection (`409`).
  - **Green**: Implement `getMyBookings` and `cancelBooking` with `PESSIMISTIC_WRITE` on `Event`.

- [ ] **B9: End-to-End Integration, Concurrency Stress Test & Demo Data Initializer**
  - **Red -> Green**: Write `EventBookingConcurrencyIT` using `@SpringBootTest` + `@Testcontainers` PostgreSQL (`postgres:16-alpine`) firing 12 concurrent threads for 3 remaining seats (asserting exactly 3 succeed, 9 fail cleanly with `409`, `seatsAvailable == 0`, total booked tickets == 3) + full end-to-end API journey IT (Admin creates event -> User searches -> User books -> User cancels -> Admin adds seats -> Admin deletes event).
  - Add idempotent `DemoDataInitializer` (`app.seed.enabled`) + OpenAPI config + JaCoCo verification (`>= 80%` service/controller, `>= 90%` security).
