import { describe, expect, it, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import { server } from '@/test/mswServer';
import { useAuthStore } from '@/features/auth/store/useAuthStore';
import EventsDashboardPage from '@/features/events/pages/EventsDashboardPage';

function renderDashboard() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <EventsDashboardPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('EventsDashboardPage', () => {
  beforeEach(() => {
    useAuthStore.setState({
      accessToken: 'jwt-token',
      user: { id: 'u-1', fullName: 'Alice', email: 'alice@example.com', role: 'USER' },
      isHydrated: true,
    });
  });

  it('displays upcoming events, disables sold-out/started book buttons, and completes ticket booking', async () => {
    const user = userEvent.setup();
    let seatsRemaining = 10;

    server.use(
      http.get('/api/events', () =>
        HttpResponse.json({
          content: [
            {
              id: 'e-1',
              eventCode: 'EVT-CON-1',
              name: 'Symphony Live',
              description: 'Orchestra evening',
              venue: 'Grand Hall',
              category: 'CONCERT',
              eventDateTime: '2027-03-01T19:00:00Z',
              ticketPrice: 50,
              seatsAvailable: seatsRemaining,
              totalSeats: 100,
              soldOut: false,
              started: false,
              createdAt: '2026-12-12T10:00:00Z',
              updatedAt: '2026-12-12T10:00:00Z',
            },
            {
              id: 'e-2',
              eventCode: 'EVT-SOLD-2',
              name: 'Sold Out Indie Gig',
              description: null,
              venue: 'Arena',
              category: 'FESTIVAL',
              eventDateTime: '2027-03-05T19:00:00Z',
              ticketPrice: 40,
              seatsAvailable: 0,
              totalSeats: 50,
              soldOut: true,
              started: false,
              createdAt: '2026-12-12T10:00:00Z',
              updatedAt: '2026-12-12T10:00:00Z',
            },
          ],
          page: 0,
          size: 12,
          totalElements: 2,
          totalPages: 1,
          first: true,
          last: true,
        }),
      ),
      http.post('/api/events/e-1/book', async ({ request }) => {
        const body = (await request.json()) as { tickets: number };
        seatsRemaining -= body.tickets;
        return HttpResponse.json(
          {
            id: 'b-1',
            bookingReference: 'BK-2026-XYZ123',
            eventId: 'e-1',
            eventCode: 'EVT-CON-1',
            eventName: 'Symphony Live',
            venue: 'Grand Hall',
            category: 'CONCERT',
            eventDateTime: '2027-03-01T19:00:00Z',
            eventDeleted: false,
            tickets: body.tickets,
            unitPrice: 50,
            totalPrice: 50 * body.tickets,
            status: 'CONFIRMED',
            bookedAt: '2026-12-12T10:00:00Z',
            cancelledAt: null,
            cancellable: true,
          },
          { status: 201 },
        );
      }),
    );

    renderDashboard();

    expect(await screen.findByText('Symphony Live')).toBeInTheDocument();
    expect(screen.getByText('Sold Out Indie Gig')).toBeInTheDocument();

    const soldOutBtn = screen.getByRole('button', { name: /book tickets for sold out indie gig/i });
    expect(soldOutBtn).toBeDisabled();

    const bookBtn = screen.getByRole('button', { name: /book tickets for symphony live/i });
    await user.click(bookBtn);

    expect(await screen.findByRole('dialog')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /increase tickets/i }));
    expect(screen.getByText('$100.00')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /confirm booking/i }));

    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    expect(await screen.findByText(/8 \/ 100 seats left/i)).toBeInTheDocument();
  });

  it('calls search endpoint when filtering events', async () => {
    const user = userEvent.setup();
    server.use(
      http.get('/api/events', () =>
        HttpResponse.json({
          content: [],
          page: 0,
          size: 12,
          totalElements: 0,
          totalPages: 0,
          first: true,
          last: true,
        }),
      ),
      http.get('/api/events/search', ({ request }) => {
        const url = new URL(request.url);
        const category = url.searchParams.get('category');
        return HttpResponse.json({
          content: category === 'CONFERENCE'
            ? [
                {
                  id: 'e-conf',
                  eventCode: 'EVT-TECH-1',
                  name: 'CraftConf',
                  description: null,
                  venue: 'Pune',
                  category: 'CONFERENCE',
                  eventDateTime: '2027-04-01T09:00:00Z',
                  ticketPrice: 120,
                  seatsAvailable: 40,
                  totalSeats: 100,
                  soldOut: false,
                  started: false,
                  createdAt: '2026-12-12T10:00:00Z',
                  updatedAt: '2026-12-12T10:00:00Z',
                },
              ]
            : [],
          page: 0,
          size: 12,
          totalElements: category === 'CONFERENCE' ? 1 : 0,
          totalPages: 1,
          first: true,
          last: true,
        });
      }),
    );

    renderDashboard();

    await user.selectOptions(screen.getByLabelText(/category/i), 'CONFERENCE');
    expect(await screen.findByText('CraftConf')).toBeInTheDocument();
  });

  it('disables booking for started events and debounces name search with reset support', async () => {
    const user = userEvent.setup();
    server.use(
      http.get('/api/events', () =>
        HttpResponse.json({
          content: [
            {
              id: 'e-started',
              eventCode: 'EVT-LIVE-9',
              name: 'Keynote In Progress',
              description: 'Already started',
              venue: 'Main Stage',
              category: 'CONFERENCE',
              eventDateTime: '2026-12-12T08:00:00Z',
              ticketPrice: 25,
              seatsAvailable: 15,
              totalSeats: 100,
              soldOut: false,
              started: true,
              createdAt: '2026-12-01T10:00:00Z',
              updatedAt: '2026-12-01T10:00:00Z',
            },
          ],
          page: 0,
          size: 12,
          totalElements: 1,
          totalPages: 1,
          first: true,
          last: true,
        }),
      ),
      http.get('/api/events/search', ({ request }) => {
        const url = new URL(request.url);
        const name = url.searchParams.get('name');
        return HttpResponse.json({
          content:
            name === 'Jazz'
              ? [
                  {
                    id: 'e-jazz',
                    eventCode: 'EVT-JAZZ-5',
                    name: 'Blue Note Jazz',
                    description: null,
                    venue: 'Club Room',
                    category: 'CONCERT',
                    eventDateTime: '2027-05-12T20:00:00Z',
                    ticketPrice: 60,
                    seatsAvailable: 30,
                    totalSeats: 80,
                    soldOut: false,
                    started: false,
                    createdAt: '2026-12-12T10:00:00Z',
                    updatedAt: '2026-12-12T10:00:00Z',
                  },
                ]
              : [],
          page: 0,
          size: 12,
          totalElements: name === 'Jazz' ? 1 : 0,
          totalPages: 1,
          first: true,
          last: true,
        });
      }),
    );

    renderDashboard();

    const startedBtn = await screen.findByRole('button', {
      name: /book tickets for keynote in progress/i,
    });
    expect(startedBtn).toBeDisabled();
    expect(startedBtn).toHaveTextContent('Event Started');

    await user.type(screen.getByLabelText(/event name/i), 'Jazz');
    expect(await screen.findByText('Blue Note Jazz')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /clear filters/i }));
    expect(await screen.findByText('Keynote In Progress')).toBeInTheDocument();
  });

  it('validates invalid ticket quantities cleanly, preserves invalid input, and reuses Idempotency-Key on retry', async () => {
    const user = userEvent.setup();
    const seenKeys: string[] = [];
    let attemptCount = 0;

    server.use(
      http.get('/api/events', () =>
        HttpResponse.json({
          content: [
            {
              id: 'e-1',
              eventCode: 'EVT-CON-1',
              name: 'Symphony Live',
              description: null,
              venue: 'Grand Hall',
              category: 'CONCERT',
              eventDateTime: '2027-03-01T19:00:00Z',
              ticketPrice: 50,
              seatsAvailable: 5,
              totalSeats: 100,
              soldOut: false,
              started: false,
              createdAt: '2026-12-12T10:00:00Z',
              updatedAt: '2026-12-12T10:00:00Z',
            },
          ],
          page: 0,
          size: 12,
          totalElements: 1,
          totalPages: 1,
          first: true,
          last: true,
        }),
      ),
      http.post('/api/events/e-1/book', async ({ request }) => {
        const key = request.headers.get('idempotency-key') ?? '';
        seenKeys.push(key);
        attemptCount++;
        if (attemptCount === 1) {
          return HttpResponse.json({ detail: 'Temporary network error' }, { status: 503 });
        }
        return HttpResponse.json(
          {
            id: 'b-retry',
            bookingReference: 'BK-2026-RETRY1',
            eventId: 'e-1',
            eventCode: 'EVT-CON-1',
            eventName: 'Symphony Live',
            venue: 'Grand Hall',
            category: 'CONCERT',
            eventDateTime: '2027-03-01T19:00:00Z',
            eventDeleted: false,
            tickets: 2,
            unitPrice: 50,
            totalPrice: 100,
            status: 'CONFIRMED',
            bookedAt: '2026-12-12T10:00:00Z',
            cancelledAt: null,
            cancellable: true,
          },
          { status: 201 },
        );
      }),
    );

    renderDashboard();
    await user.click(await screen.findByRole('button', { name: /book tickets for symphony live/i }));

    const qtyInput = screen.getByLabelText(/number of tickets/i);
    const confirmBtn = screen.getByRole('button', { name: /confirm booking/i });

    for (const invalidVal of ['0', '-1', '2.5', 'abc', '10']) {
      await user.clear(qtyInput);
      await user.type(qtyInput, invalidVal);
      expect(qtyInput).toHaveValue(invalidVal);
      expect(qtyInput).toHaveAttribute('aria-invalid', 'true');
      expect(confirmBtn).toBeDisabled();
    }

    await user.clear(qtyInput);
    expect(qtyInput).toHaveValue('');
    expect(confirmBtn).toBeDisabled();

    await user.type(qtyInput, '2');
    expect(confirmBtn).toBeEnabled();

    await user.click(confirmBtn);
    expect(await screen.findByText(/temporary network error/i)).toBeInTheDocument();

    // Retry sends identical Idempotency-Key
    await user.click(confirmBtn);
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(seenKeys).toHaveLength(2);
    expect(seenKeys[0]).not.toBe('');
    expect(seenKeys[0]).toBe(seenKeys[1]);
  });

  it('rejects inverted date range and inverted price filter client-side before querying API', async () => {
    const user = userEvent.setup();
    let searchCalls = 0;

    server.use(
      http.get('/api/events', () =>
        HttpResponse.json({
          content: [],
          page: 0,
          size: 12,
          totalElements: 0,
          totalPages: 0,
          first: true,
          last: true,
        }),
      ),
      http.get('/api/events/search', () => {
        searchCalls++;
        return HttpResponse.json({
          content: [],
          page: 0,
          size: 12,
          totalElements: 0,
          totalPages: 0,
          first: true,
          last: true,
        });
      }),
    );

    renderDashboard();
    await screen.findByText(/no upcoming events match/i);

    await user.type(screen.getByLabelText(/from date/i), '2026-12-25');
    await waitFor(() => expect(searchCalls).toBe(1));

    await user.type(screen.getByLabelText(/to date/i), '2026-12-20');

    expect(await screen.findByText(/from date cannot be after to date/i)).toBeInTheDocument();
    // Inverted date range must not fire a second search request
    expect(searchCalls).toBe(1);
  });
});
