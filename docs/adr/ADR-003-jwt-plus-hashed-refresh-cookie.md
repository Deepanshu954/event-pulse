# ADR-003: Stateless JWT Access Token + Hashed `httpOnly` Refresh Cookie

## Status
Accepted

## Context
The API must serve both stateless REST/Swagger clients (`Authorization: Bearer <token>`) and a browser-based React SPA requiring secure session longevity without exposing long-lived credentials in `localStorage`.

## Decision
1. Issue short-lived (`15 min`) HMAC-SHA256 signed JWT access tokens returned in the JSON body (`AuthResponse`) and held in memory on the React client (`Zustand` without persisting access tokens to `localStorage`).
2. Issue opaque `7-day` refresh tokens persisted as SHA-256 hashes in PostgreSQL (`refresh_tokens`) and transmitted solely in an `httpOnly`, `SameSite=Strict`, `Path=/api/auth` cookie.
3. Rotate refresh tokens on every `/api/auth/refresh` call and revoke all active tokens for a user if token reuse is detected.

## Consequences
- **Positive**: Immune to XSS token harvesting for persistent sessions while maintaining effortless Bearer header usage for API tests and Swagger UI.
- **Trade-off**: Requires `withCredentials: true` and strict CORS origin allowlisting (`allowCredentials = true`, explicit origin, never `*`).
