# Project Brief: EventPulse

**Project Name:** EventPulse (`event-pulse`)
**Date:** 2026-12-12
**Context:** Full-Stack Event Ticket Booking System (Incubyte TDD Kata Assessment)

## 1. Core Purpose
EventPulse is a full-stack Event Ticket Booking platform enabling attendees to discover, search, filter, and atomically book upcoming events (concerts, conferences, sports, theatre) while empowering administrators to manage event inventory and seat capacity with zero overselling under concurrent load.

## 2. Target Users
- **Attendee (`USER`)**: Registers, signs in, browses upcoming events, searches/filters by name, venue, category, date range, and price range, books tickets atomically, views booking history, and cancels eligible future bookings.
- **Event Administrator (`ADMIN`)**: Performs all attendee capabilities plus full event lifecycle management (create, update, soft-delete events) and dynamic seat capacity expansion (`add-seats`).

## 3. Core Features (MVP — 100% Assessment Scope)
- **Authentication & RBAC**: JWT-based authentication (`POST /api/auth/register`, `POST /api/auth/login`), BCrypt password hashing, refresh token rotation (`httpOnly` cookie), role-based access control (`USER`, `ADMIN`), and auth rate limiting.
- **Event Catalog & Search**: Admin CRUD (`POST /api/events`, `PUT /api/events/{id}`, `DELETE /api/events/{id}`), upcoming event listing (`GET /api/events`), multi-criteria search (`GET /api/events/search`), and dynamic seat expansion (`POST /api/events/{id}/add-seats`).
- **Atomic Ticket Booking & Cancellation**: Concurrent-safe ticket booking (`POST /api/events/{id}/book`) enforcing unique event codes, positive integer ticket counts, available capacity, and future-only event validation; user booking ledger (`GET /api/bookings/me`) and transactional cancellation (`POST /api/bookings/{id}/cancel`) returning seats atomically.
- **Modern React + Tailwind SPA**: Responsive dashboard, URL-synced search/filter controls, interactive booking modal with live total calculation, disabled state for sold-out/started events, "My Bookings" view with cancellation flow, and Admin management console.

## 4. Quality & Craftsmanship Requirements
- **Strict TDD (Red -> Green -> Refactor)** commit history, especially across backend domain/service/controller/concurrency slices.
- **Zero In-Memory DB Shortcuts**: Real PostgreSQL 16+ database with Flyway migrations in production/Docker and Testcontainers (`@ServiceConnection`) in integration tests.
- **SOLID & Clean Code**: Feature-modular Java 21 / Spring Boot 3.5 backend, immutable `record` DTOs, RFC 7807 `ProblemDetail` error handling, strict TypeScript frontend.
- **DevOps & CI/CD**: Multi-stage non-root Dockerfiles, `compose.yaml`, GitHub Actions CI, Spring Boot Actuator probes, Prometheus metrics, Swagger/OpenAPI spec.

## 5. Technical Constraints & Architectural Decisions
- **Backend**: Java 21 bytecode (`--release 21`) + Spring Boot 3.5.16 + Spring Security + Spring Data JPA + Flyway + PostgreSQL 16.
- **Frontend**: React 19 + TypeScript + Vite + Tailwind CSS v4 + TanStack Query + Zustand + React Hook Form + Zod.
- **Architecture**: Modular Monolith (`auth`, `event`, `booking`, `common`) with PostgreSQL row-level `PESSIMISTIC_WRITE` locks + `@Version` optimistic locking.
