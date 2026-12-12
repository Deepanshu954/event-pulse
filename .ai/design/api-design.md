# API & Error Contract Design: EventPulse

All endpoints conform to the OpenAPI 3.1 contract in `openapi.yaml` and emit **RFC 7807 `ProblemDetail`** (`application/problem+json`) on all 4xx/5xx responses.

---

## 1. Error Response Format (RFC 7807 `ProblemDetail`)

```json
{
  "type": "https://eventpulse.dev/errors/business-conflict",
  "title": "Business Rule Violation",
  "status": 409,
  "detail": "Event code 'EVT-2026-01' is already in use.",
  "instance": "/api/events",
  "traceId": "9f8c7b6a5d4e3f2a",
  "timestamp": "2026-12-12T09:00:00Z",
  "errors": {
    "tickets": "must be greater than or equal to 1"
  }
}
```

### Status Code Mapping
- `200 OK`: Successful read, update, add-seats, cancel, login, refresh.
- `201 Created`: Successful user registration (`POST /api/auth/register`), event creation (`POST /api/events`), ticket booking (`POST /api/events/{id}/book`).
- `204 No Content`: Event deletion (`DELETE /api/events/{id}`), logout (`POST /api/auth/logout`).
- `400 Bad Request`: Jakarta Bean Validation failure, malformed JSON, non-integer ticket count, invalid UUID path parameter.
- `401 Unauthorized`: Missing/expired/invalid JWT, bad login credentials, invalid/expired refresh token.
- `403 Forbidden`: Non-admin accessing Admin-only endpoints, or user attempting to cancel another user's booking.
- `404 Not Found`: Event or Booking ID does not exist (or Event was soft-deleted).
- `409 Conflict`: Duplicate `eventCode`, insufficient seats, booking a past event, cancelling after event start, double cancellation, optimistic/pessimistic lock conflict.
- `423 Locked` / `429 Too Many Requests`: Account temporarily locked after repeated failed logins or rate limit exceeded (includes `Retry-After` header).

---

## 2. Auth Module (`/api/auth`)

| Method | Path | Access | Request DTO | Response DTO | Codes |
|---|---|---|---|---|---|
| `POST` | `/api/auth/register` | Public (Rate Limited) | `RegisterRequest(fullName, email, password)` | `AuthResponse(accessToken, tokenType, expiresInSeconds, user)` + `Set-Cookie: ep_refresh=...` | `201, 400, 409, 429` |
| `POST` | `/api/auth/login` | Public (Rate Limited) | `LoginRequest(email, password)` | `AuthResponse(...)` + `Set-Cookie: ep_refresh=...` | `200, 400, 401, 423, 429` |
| `POST` | `/api/auth/refresh` | Public (Cookie) | Cookie `ep_refresh` | `AuthResponse(...)` + rotated `Set-Cookie` | `200, 401` |
| `POST` | `/api/auth/logout` | Public/Auth | Cookie `ep_refresh` | Clears cookie & revokes DB token | `204` |
| `GET` | `/api/auth/me` | Protected (`USER`/`ADMIN`) | — | `UserSummaryResponse(id, fullName, email, role)` | `200, 401` |

---

## 3. Event Module (`/api/events` & `/api/admin/events`)

| Method | Path | Access | Request / Query Params | Response DTO | Codes |
|---|---|---|---|---|---|
| `POST` | `/api/events` | `ADMIN` only | `CreateEventRequest(eventCode, name, description, venue, category, eventDateTime, ticketPrice, seatsAvailable)` | `EventResponse` | `201, 400, 401, 403, 409` |
| `GET` | `/api/events` | Protected (`USER`/`ADMIN`) | `?page=0&size=12&sort=eventDateTime,asc` | `PageResponse<EventResponse>` (upcoming only: `eventDateTime > now`) | `200, 401` |
| `GET` | `/api/events/search` | Protected (`USER`/`ADMIN`) | `?name=&venue=&category=&dateFrom=&dateTo=&minPrice=&maxPrice=&page=0&size=12&sort=eventDateTime,asc` | `PageResponse<EventResponse>` | `200, 400, 401` |
| `GET` | `/api/events/{id}` | Protected (`USER`/`ADMIN`) | Path `id: UUID` | `EventResponse` | `200, 401, 404` |
| `PUT` | `/api/events/{id}` | `ADMIN` only | `UpdateEventRequest(eventCode, name, description, venue, category, eventDateTime, ticketPrice, seatsAvailable)` | `EventResponse` | `200, 400, 401, 403, 404, 409` |
| `DELETE` | `/api/events/{id}` | `ADMIN` only | Path `id: UUID` | Empty body (soft deletes event) | `204, 401, 403, 404` |
| `POST` | `/api/events/{id}/add-seats` | `ADMIN` only | `AddSeatsRequest(seats)` (`@Min(1)`) | `EventResponse` | `200, 400, 401, 403, 404, 409` |
| `GET` | `/api/admin/events` | `ADMIN` only | `?includePast=true&page=0&size=20` | `PageResponse<EventResponse>` | `200, 401, 403` |

### `EventResponse` Fields
```java
public record EventResponse(
    UUID id,
    String eventCode,
    String name,
    String description,
    String venue,
    EventCategory category,
    OffsetDateTime eventDateTime,
    BigDecimal ticketPrice,
    int seatsAvailable,
    int totalSeats,
    boolean soldOut,
    boolean started,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt
) {}
```

---

## 4. Booking Module (`/api/events/{id}/book` & `/api/bookings`)

| Method | Path | Access | Request DTO | Response DTO | Codes |
|---|---|---|---|---|---|
| `POST` | `/api/events/{id}/book` | Protected (`USER`/`ADMIN`) | `BookTicketsRequest(tickets)` (`@NotNull @Min(1)`) | `BookingResponse` | `201, 400, 401, 404, 409` |
| `GET` | `/api/bookings/me` | Protected (`USER`/`ADMIN`) | `?page=0&size=20` | `PageResponse<BookingResponse>` | `200, 401` |
| `POST` | `/api/bookings/{id}/cancel` | Protected (Booking owner only) | Path `id: UUID` | `BookingResponse` (status=`CANCELLED`) | `200, 401, 403, 404, 409` |

### `BookingResponse` Fields
```java
public record BookingResponse(
    UUID id,
    String bookingReference,
    UUID eventId,
    String eventCode,
    String eventName,
    String venue,
    EventCategory category,
    OffsetDateTime eventDateTime,
    boolean eventDeleted,
    int tickets,
    BigDecimal unitPrice,
    BigDecimal totalPrice,
    BookingStatus status,
    OffsetDateTime bookedAt,
    OffsetDateTime cancelledAt,
    boolean cancellable
) {}
```
