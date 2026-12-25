# EventPulse

An event ticket booking system that never sells more tickets than there are seats, even when many people book at the same moment. Built with Java 21, Spring Boot, PostgreSQL and React.

**[Open the live app](https://event-pulse-rose.vercel.app)** · [![CI](https://github.com/Deepanshu954/event-pulse/actions/workflows/ci.yml/badge.svg)](https://github.com/Deepanshu954/event-pulse/actions/workflows/ci.yml) · [Architecture](docs/ARCHITECTURE.md) · [API](docs/API.md) · [Design decisions](docs/adr/)

![List of upcoming events with search and filters](docs/screenshots/02-events-dashboard.png)

## The interesting parts

| Problem | Solution |
| --- | --- |
| Two people book the last seat at once | The event's row is locked (`SELECT … FOR UPDATE`) until the booking is saved, so the second person sees the new seat count. Database rules forbid a negative number of seats. |
| A phone loses its connection and sends the booking again | Each request can carry an `Idempotency-Key`. The same key returns the first booking and does not create another. |
| Someone cancels while others book | Both wait for the same lock, so no seat is lost or counted twice. |
| A login cookie is stolen | Refresh tokens work once. If an old one is used again, all of that person's sessions end. |
| Search text contains `%` or `_` | Special characters are escaped, and trigram indexes keep the search fast. |

These cases are tested against a real PostgreSQL server, for example with [many threads booking and cancelling at once](backend/src/test/java/com/eventpulse/integration/EventBookingConcurrencyIT.java).

## How it is built

```mermaid
flowchart LR
    B["React 19<br/>TypeScript"] -->|"/api"| N["Nginx"]
    N --> A["Spring Boot 3.5<br/>auth · events · bookings"]
    A -->|"Flyway, row locks"| D[("PostgreSQL 16")]
```

The backend is one application, split into the modules `auth`, `event` and `booking`. Reasons and alternatives are in the [design decisions](docs/adr/).

## Run it

You need Docker.

```bash
git clone https://github.com/Deepanshu954/event-pulse.git
cd event-pulse
cp .env.example .env      # set your own passwords
docker compose up --build -d --wait
```

| Address | What it is |
| --- | --- |
| <http://localhost:3000> | The app |
| <http://127.0.0.1:8080/swagger-ui/index.html> | API documentation |

To work on the code without Docker images, start PostgreSQL with `docker compose up -d postgres`, then run `./mvnw spring-boot:run` in `backend` and `npm ci && npm run dev` in `frontend`.

`docker compose -f compose.yaml -f compose.prod.yaml up -d --wait` starts the production setup. It only opens the web server's port, needs your own secrets and refuses to start with demo data.

## Tests

```bash
cd backend && ./mvnw verify                       # needs Docker for PostgreSQL
cd frontend && npm ci && npm run test:coverage
```

| Part | Tests | Lines covered |
| --- | --: | --: |
| Backend, without a database | 895 | 89% (all backend tests) |
| Backend, with PostgreSQL | 33 | |
| Frontend | 324 | 89% |

Most of the 895 tests are generated from tables of input combinations, for example every invalid sign-up form. About 75 are written one by one. The [test report](docs/TEST_REPORT.md) has the details.

## Limits

- The limit on login attempts is kept in memory, so it only works for a single server.
- The live app runs on free hosting. After a break, the first page can take about 15 seconds.

## More pictures

| Book tickets | My bookings | Admin |
| :--: | :--: | :--: |
| ![Dialog for booking tickets](docs/screenshots/03-book-tickets-modal.png) | ![List of own bookings with a cancel button](docs/screenshots/04-my-bookings.png) | ![Admin page for managing events](docs/screenshots/05-admin-console.png) |

[Changelog](CHANGELOG.md) · [Contributing](CONTRIBUTING.md) · [MIT license](LICENSE)
