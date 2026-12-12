# Frontend Tasks (`frontend/` — React 19 / TypeScript / Vite / Tailwind CSS)

- [x] **F1: Project Scaffold, Tailwind CSS, Design Tokens & Core UI Primitives**
  - Initialize Vite React-TS project (`frontend/`), install `react-router-dom`, `@tanstack/react-query`, `zustand`, `react-hook-form`, `@hookform/resolvers`, `zod`, `axios`, `lucide-react`, `sonner`, `tailwindcss`, `@tailwindcss/vite`, plus `vitest`, `@testing-library/react`, `@testing-library/user-event`, `msw`, `jsdom`, `@vitest/coverage-v8`.
  - Configure `vite.config.ts` (`@` alias, `/api` dev proxy to backend, `manualChunks` splitting `react-vendor`, `query-vendor`, `ui-vendor`), semantic design tokens in `src/index.css` matching `DESIGN.md`, and reusable accessible UI primitives (`Button`, `Card`, `Badge`, `Input`, `Select`, `Modal`, `Skeleton`, `EmptyState`, `ErrorBanner`).

- [x] **F2: API Client (Bearer + 401 Refresh Mutex + ProblemDetail Parser), Auth Store & Auth Pages**
  - Implement `src/lib/apiClient.ts` (injects memory JWT, queues concurrent 401 refreshes via single promise mutex, normalizes RFC 7807 `ProblemDetail`), `useAuthStore` (Zustand), `ProtectedRoute` / `AdminRoute`, `LoginPage` & `RegisterPage` (React Hook Form + Zod + demo quick-fill helpers).
  - Write Vitest + RTL + MSW tests for Login & Register validation, error states, and auth redirect.

- [ ] **F3: Upcoming Events Dashboard, Search/Filter Toolbar & Atomic Book Tickets Modal**
  - Implement `EventsDashboardPage`, `EventFilterBar` (URL-synced `useSearchParams` for name, venue, category, dateFrom/dateTo, minPrice/maxPrice), `EventCard` (inventory progress bar, disabled Book button when sold out or started), and `BookTicketsModal` (integer ticket stepper, live total price calculation, instant TanStack Query cache invalidation + toast).
  - Write Vitest + RTL + MSW tests covering event rendering, filtering, sold-out/started disabled buttons, and booking flow.

- [ ] **F4: My Bookings Page & Cancellation Confirmation Flow**
  - Implement `MyBookingsPage`, summary metrics strip, `BookingCard` (reference, unit/total price, status badge, conditional Cancel CTA), and `CancelBookingModal` with optimistic/invalidated cache refresh.
  - Write Vitest + RTL + MSW tests covering booking list, cancel button visibility rules, and cancellation flow.

- [ ] **F5: Admin Events Management Console (Create, Edit, Delete, Add Seats)**
  - Implement `AdminDashboardPage` (`ADMIN` role guarded), `AdminEventTable` (upcoming/all toggle), `EventFormModal` (Zod validated), `AddSeatsModal` (`+10/+25/+50/+100` quick presets + custom input), and `DeleteEventModal`.
  - Write Vitest + RTL + MSW tests covering admin CRUD, add-seats modal, and role access guards.

- [ ] **F6: App Shell, ErrorBoundary, Lazy Code Splitting & Build/Lint/Test Verification**
  - Wire `React.lazy` + `<Suspense>` route splitting, responsive `Navbar`, `404`/`403` fallback pages, verify `tsc --noEmit`, `npm run build`, `npm run lint`, and `npm test -- --coverage`.
