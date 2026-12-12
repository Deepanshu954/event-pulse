# Project Conventions: EventPulse (THE GOLDEN FILE)

All code, tests, migrations, and documentation in this repository MUST strictly adhere to these conventions.

---

## 1. Java & Spring Boot Backend Conventions

### Package Structure (Package-by-Feature)
- Base package: `com.eventpulse`
- Feature modules: `com.eventpulse.modules.{auth|event|booking}.{controller|service|repository|domain|dto|mapper|security}`
- Shared cross-cutting infrastructure: `com.eventpulse.common.{config|domain|exception|web}`

### OOP, Encapsulation & Modern Java Rules
- **Constructor Injection Only**: Never use `@Autowired` field injection. Services, controllers, and filters take `private final` dependencies via constructors.
- **Immutable `record` DTOs**: Every request and response payload MUST be a Java `record` (`RegisterRequest`, `CreateEventRequest`, `EventResponse`, `BookingResponse`, `PageResponse<T>`).
- **No Lombok on JPA Entities (and avoided across project)**: Do not use Lombok `@Data`, `@ToString`, or `@EqualsAndHashCode`. Use explicit constructors, getters, and controlled domain mutation methods (`event.reserveSeats(tickets)`, `event.releaseSeats(tickets)`, `event.addSeats(seats)`, `booking.cancel(now)`).
- **`Optional<T>` Usage**: Use `Optional<T>` strictly as method return types (never as entity fields, DTO fields, or method parameters).
- **Time & Money**:
  - Always use `BigDecimal` (`NUMERIC(12, 2)`) for prices and totals; never `double`/`float`.
  - Always use `OffsetDateTime` in UTC paired with an injected `java.time.Clock` bean (`OffsetDateTime.now(clock)`).

### Data Access & Transaction Rules
- Every JPA entity extends `BaseEntity` (`UUID id`, `OffsetDateTime createdAt`, `OffsetDateTime updatedAt`, `@Version Long version`).
- All `@ManyToOne` / `@OneToMany` associations MUST use `fetch = FetchType.LAZY`.
- Services use class-level `@Transactional(readOnly = true)` and method-level `@Transactional(rollbackFor = Exception.class)` on mutations.
- Never self-invoke `@Transactional` methods within the same class.
- Seat mutations (`book`, `add-seats`, `cancel`) MUST acquire `LockModeType.PESSIMISTIC_WRITE` (`lock.timeout = 3000ms`) on the `Event` entity before mutating `seatsAvailable`.
- Repositories prevent N+1 queries via `JOIN FETCH` or `@EntityGraph`.
- Flyway migrations in `src/main/resources/db/migration/` are strictly forward-only (`V1__init_schema.sql`, `V2__...`).

### REST API & RFC 7807 Error Format
- DTO naming: `{Action}{Entity}Request` / `Create{Entity}Request` / `Update{Entity}Request` / `{Entity}Response`.
- JSON property naming: `camelCase`.
- Validation: Jakarta Bean Validation (`@NotBlank`, `@NotNull`, `@Email`, `@Min`, `@DecimalMin`, `@Size`) enforced via `@Valid` on `@RequestBody` and `@ModelAttribute`.
- Errors: `@RestControllerAdvice` extending `ResponseEntityExceptionHandler` returns `application/problem+json` RFC 7807 `ProblemDetail` including `type`, `title`, `status`, `detail`, `instance`, `traceId`, `timestamp`, and optional `errors` map. Never expose stack traces or raw SQL messages.

### Import Order (Java)
1. `com.eventpulse.*` / project imports or `java.*` / `jakarta.*` / `org.springframework.*` / third-party (consistent alphabetical grouping, zero wildcard imports except static assertions in tests).

### Java Testing & TDD Rules
- Unit tests: `*Test.java` (JUnit 5 + Mockito + AssertJ).
- Web slice tests: `*ControllerTest.java` (`@WebMvcTest` + `MockMvc` + Spring Security test support).
- Persistence & concurrency integration tests: `*IT.java` / `*IntegrationTest.java` (`@SpringBootTest` + `@Testcontainers` + `@ServiceConnection` `PostgreSQLContainer<>("postgres:16-alpine")`).
- **Commit discipline**: Follow **Red (`test:`) -> Green (`feat:`) -> Refactor (`refactor:`)** commits with AI co-author trailer (`Co-authored-by: Gemini (Antigravity) <AI@users.noreply.github.com>` after two empty lines).

---

## 2. Database Conventions (PostgreSQL 16+)
- Table names: `snake_case`, plural (`users`, `refresh_tokens`, `events`, `bookings`).
- Column names: `snake_case` (`event_code`, `event_date_time`, `seats_available`, `unit_price`, `total_price`).
- Foreign key columns: `{singular_table}_id` (`user_id`, `event_id`).
- Explicit `CHECK` constraints, `ON DELETE` clauses, and partial/composite indexes for all queries.

---

## 3. TypeScript & React Frontend Conventions

### Folder & File Naming
- Feature slices: `src/features/{featureName}/{api|components|hooks|pages|store|types}/`.
- Components & Pages: `PascalCase.tsx` (`EventCard.tsx`, `EventsDashboardPage.tsx`).
- Hooks & Utilities: `camelCase.ts` (`useEventsQuery.ts`, `formatters.ts`).
- Tests: `{Target}.test.tsx` / `{target}.test.ts` (Vitest + React Testing Library + MSW).

### Coding & State Rules
- `strict: true` TypeScript (no `any`).
- Server state strictly managed by **TanStack Query** (`queryKeys` factory per feature); client auth session state in **Zustand** (`useAuthStore`).
- Forms strictly built with **React Hook Form + Zod** matching backend Jakarta validation rules.
- All error handling parses RFC 7807 `ProblemDetail.detail` cleanly via `extractApiErrorMessage()`.
- Route pages MUST be lazy-loaded (`React.lazy` + `<Suspense>`) for optimal bundle splitting.

---

## 4. Git & AI Transparency Conventions
- Conventional commits: `feat:`, `test:`, `refactor:`, `fix:`, `docs:`, `chore:`, `ci:`.
- Every AI-assisted commit ends with **two empty lines** followed by:
  `Co-authored-by: Gemini (Antigravity) <AI@users.noreply.github.com>`
