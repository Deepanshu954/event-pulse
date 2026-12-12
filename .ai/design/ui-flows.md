# UI Flows & Screen Specifications: EventPulse

## 1. Navigation & Route Map

```mermaid
flowchart LR
    Root["/"] -->|Authenticated| Events["/events (Upcoming Dashboard)"]
    Root -->|Unauthenticated| Login["/login"]
    Login <--> Register["/register"]
    Events --> Bookings["/bookings (My Bookings)"]
    Events -->|Role == ADMIN| Admin["/admin (Admin Console)"]
    Bookings --> Events
    Admin --> Events
```

---

## 2. Screen Breakdown & States

### Screen 1: Login & Register (`/login`, `/register`)
- **Layout**: Responsive 2-column split (Desktop: Brand manifesto & upcoming preview card left, clean form card right; Mobile: single focused form card).
- **Form Fields**:
  - Login: `email`, `password` (with show/hide toggle), Submit button, "Quick Fill Demo Attendee" / "Quick Fill Demo Admin" convenience helpers for evaluator testing.
  - Register: `fullName`, `email`, `password` (strength hint: min 8 chars), `confirmPassword`, Submit button.
- **States**: Inline Zod validation errors, submitting spinner on button, server error banner displaying RFC 7807 `ProblemDetail.detail` (e.g., invalid credentials or rate-limit countdown).

### Screen 2: Upcoming Events Dashboard (`/events`)
- **Header**: Page title ("Upcoming Events"), live count badge, quick link to "My Bookings".
- **Search & Filter Bar (`EventFilterBar`)**:
  - Keyword inputs: `Event Name`, `Venue`
  - Category selector (`All`, `Concert`, `Conference`, `Sports`, `Theatre`, `Workshop`, `Festival`, `Other`)
  - Date range (`From Date`, `To Date`)
  - Price range (`Min Price`, `Max Price`)
  - Clear Filters button + URL-synced query params (`useSearchParams`).
- **Event Grid (`1 col mobile / 2 col md / 3 col xl`)**:
  - **Event Card**:
    - Category chip + Monospace `eventCode` (`EVT-CON-101`)
    - Title (`name`), Venue (`MapPin`), Date & Time (`CalendarClock`)
    - Seat availability bar & status pill (`140 / 200 seats left`, `Only 4 left!`, `Sold Out`, `Started`)
    - Price (`$75.00`) + **Book Tickets** button (`disabled` when `soldOut || started`!)
- **Book Tickets Modal (`BookTicketsModal`)**:
  - Displays event summary, remaining seats, integer ticket stepper (`1` to `seatsAvailable`), live total (`tickets × ticketPrice`), Confirm Booking action.
  - Refreshes events & bookings cache via TanStack Query invalidation on `201 Created`, shows success toast with `bookingReference`.
- **States**: Skeleton grid matching card height (zero CLS), informative empty state ("No matching upcoming events" with "Reset filters" CTA), RFC 7807 error banner with Retry button.

### Screen 3: My Bookings (`/bookings`)
- **Summary Strip**: Confirmed bookings count, total tickets held, total active spend.
- **Booking List (`BookingCard`)**:
  - Monospace `bookingReference` (`BK-...`), Status badge (`CONFIRMED` emerald, `CANCELLED` slate/rose)
  - Event Name, Venue, Event Date & Time (plus notice if event was archived by admin)
  - Breakdown: `{tickets} tickets × ${unitPrice} = ${totalPrice}` + booked timestamp
  - **Cancel Booking** button rendered ONLY when `booking.cancellable === true` (`CONFIRMED` & event has not started & event not deleted), opening `CancelBookingModal` warning that seats will be released back to inventory.
- **States**: Skeleton rows, empty state ("No bookings yet" + "Browse Events" CTA), RFC 7807 error banner.

### Screen 4: Admin Events Console (`/admin`) — `ADMIN` role only
- **Header**: "Event Management Console" + **Create Event** primary CTA.
- **Admin Controls**:
  - Toggle: `Upcoming Only` vs `Include Past Events` (`GET /api/admin/events`)
  - Responsive Admin Table (`AdminEventTable`): Code, Name, Category, Venue, Date & Time, Price, Seats (`available / total`), Actions (`+ Seats`, `Edit`, `Delete`).
- **Modals**:
  - `EventFormModal` (Create & Update): React Hook Form + Zod validation matching Jakarta Bean Validation rules (`eventCode`, `name`, `description`, `venue`, `category`, `eventDateTime`, `ticketPrice`, `seatsAvailable`).
  - `AddSeatsModal`: Enter positive integer `seats` (`@Min(1)`) or quick chips (`+10`, `+25`, `+50`, `+100`).
  - `DeleteEventModal`: Confirms soft deletion of event with clear explanation.

---

## 3. Accessibility & Performance Budget
- **WCAG AA Compliance**: Semantic `<header>`, `<nav>`, `<main>`, `<label htmlFor>` associations, keyboard Esc/focus support on modals, `aria-disabled` / `disabled` attributes with screen-reader reasons on sold-out/started buttons, `focus-visible` outlines.
- **Core Web Vitals**: `React.lazy` per page, Vite `manualChunks` (`react-vendor`, `query-vendor`, `ui-vendor`), explicit skeleton dimensions (`CLS < 0.05`), zero sequential `useEffect` fetch waterfalls.
