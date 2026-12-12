# ADR-001: Canonical `/api/**` Paths Aligned with Assessment Specification

## Status
Accepted

## Context
Generic API guidelines often default to `/api/v1/...` versioning prefixes. However, the Incubyte Event Ticket Booking System specification defines exact endpoint routes under `/api/auth/**`, `/api/events/**`, and `/api/bookings/**`.

## Decision
Expose all endpoints on `/api/**` (`/api/auth/register`, `/api/auth/login`, `/api/events`, `/api/events/search`, `/api/events/{id}`, `/api/events/{id}/book`, `/api/events/{id}/add-seats`, `/api/bookings/me`, `/api/bookings/{id}/cancel`) as the canonical primary paths.

## Consequences
- **Positive**: 100% compatibility with specification checks, reviewer curl scripts, and automated verification.
- **Mitigation**: Future breaking API changes can introduce header-based media versioning or `/api/v2/` routes without breaking v1 consumers.
