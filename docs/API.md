# EventPulse REST API Reference

Base URL: `http://localhost:8080` (or via Frontend Nginx proxy at `http://localhost:3000/api`)  
Interactive Swagger UI (dev profile): `/swagger-ui/index.html` · OpenAPI Contract: [`openapi.yaml`](../openapi.yaml)

All errors conform to **RFC 7807 `ProblemDetail`** (`application/problem+json`) with `type`, `title`, `status`, `detail`, `instance`, `traceId`, `timestamp`, and optional field `errors` map.

---

## 1. Authentication (`/api/auth`)

| Method | Endpoint | Auth | Description | Status Codes |
|---|---|---|---|---|
| `POST` | `/api/auth/register` | Public (Rate Limited) | Register a new `USER` account; returns `AuthResponse` and sets `ep_refresh` `HttpOnly; SameSite=Strict` cookie | `201`, `400`, `409`, `429` |
| `POST` | `/api/auth/login` | Public (Rate Limited) | Authenticate user; locks account for 15 min after 5 consecutive failures | `200`, `400`, `401`, `423`, `429` |
| `POST` | `/api/auth/refresh` | `ep_refresh` Cookie | Rotate refresh cookie and issue a fresh 15-min JWT access token (revokes all sessions on token reuse) | `200`, `401` |
| `POST` | `/api/auth/logout` | Cookie / Public | Revoke refresh token in DB and clear `ep_refresh` cookie | `204` |
| `GET` | `/api/auth/me` | Bearer JWT | Return current authenticated user summary (`id`, `fullName`, `email`, `role`) | `200`, `401` |

---

## 2. Events (`/api/events` & `/api/admin/events`)

| Method | Endpoint | Auth | Description | Status Codes |
|---|---|---|---|---|
| `POST` | `/api/events` | `ADMIN` only | Create a new upcoming event (enforces unique `eventCode` & future date) | `201`, `400`, `401`, `403`, `409` |
| `GET` | `/api/events` | Authenticated | List upcoming non-deleted events (`?page=0&size=12&sort=eventDateTime,asc`) | `200`, `401` |
| `GET` | `/api/events/search` | Authenticated | Filter upcoming events by `name`, `venue`, `category`, `dateFrom`/`startDate`, `dateTo`/`endDate` (ISO-8601 or `YYYY-MM-DD`), `minPrice`, `maxPrice` | `200`, `400`, `401` |
| `GET` | `/api/events/{id}` | Authenticated | Retrieve single active event details | `200`, `401`, `404` |
| `PUT` | `/api/events/{id}` | `ADMIN` only | Update event details (enforces unique `eventCode` across other active events) | `200`, `400`, `401`, `403`, `404`, `409` |
| `DELETE` | `/api/events/{id}` | `ADMIN` only | Soft-delete an event (`deleted_at`) while preserving historical booking receipts | `204`, `401`, `403`, `404` |
| `POST` | `/api/events/{id}/add-seats` | `ADMIN` only | Atomically add `seats` (`>= 1`, whole number) via `PESSIMISTIC_WRITE` lock | `200`, `400`, `401`, `403`, `404`, `409` |
| `GET` | `/api/admin/events` | `ADMIN` only | List all active events for administration (`?includePast=true`) | `200`, `401`, `403` |

---

## 3. Bookings (`/api/events/{id}/book` & `/api/bookings`)

| Method | Endpoint | Auth | Description | Status Codes |
|---|---|---|---|---|
| `POST` | `/api/events/{id}/book` | Authenticated | Atomically book `tickets` (`>= 1` whole integer, `<= seatsAvailable`) for a future event | `201`, `400`, `401`, `404`, `409` |
| `GET` | `/api/bookings/me` | Authenticated | View logged-in user's bookings ordered newest first | `200`, `401` |
| `POST` | `/api/bookings/{id}/cancel` | Owner only | Cancel a `CONFIRMED` booking before event start and return tickets atomically to `seatsAvailable` | `200`, `401`, `403`, `404`, `409` |
