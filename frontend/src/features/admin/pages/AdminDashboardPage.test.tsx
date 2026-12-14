import { describe, expect, it, beforeEach } from 'vitest';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import { server } from '@/test/mswServer';
import { useAuthStore } from '@/features/auth/store/useAuthStore';
import type { EventCategory, EventItem } from '@/features/events/types/event';
import AdminDashboardPage from '@/features/admin/pages/AdminDashboardPage';

function renderAdminConsole() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <AdminDashboardPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('AdminDashboardPage', () => {
  beforeEach(() => {
    useAuthStore.setState({
      accessToken: 'admin-jwt',
      user: { id: 'a-1', fullName: 'Admin', email: 'admin@eventpulse.dev', role: 'ADMIN' },
      isHydrated: true,
    });
  });

  it('creates an event, adds seats, and deletes an event via modals', async () => {
    const user = userEvent.setup();
    let events: EventItem[] = [
      {
        id: 'e-1',
        eventCode: 'EVT-CONF-1',
        name: 'CraftConf',
        description: 'Tech summit',
        venue: 'Pune',
        category: 'CONFERENCE',
        eventDateTime: '2027-04-10T09:00:00Z',
        ticketPrice: 120,
        seatsAvailable: 100,
        totalSeats: 100,
        soldOut: false,
        started: false,
        createdAt: '2026-12-12T10:00:00Z',
        updatedAt: '2026-12-12T10:00:00Z',
      },
    ];

    server.use(
      http.get('/api/admin/events', ({ request }) => {
        const url = new URL(request.url);
        const page = Number(url.searchParams.get('page') ?? '0');
        return HttpResponse.json({
          content: page === 0 ? events : [],
          page,
          size: 20,
          totalElements: events.length,
          totalPages: 1,
          first: true,
          last: true,
        });
      }),
      http.get('/api/admin/events/summary', () =>
        HttpResponse.json({
          totalEvents: events.length,
          totalAvailableSeats: events.reduce((s, e) => s + e.seatsAvailable, 0),
          soldOutEvents: events.filter((e) => e.soldOut).length,
        }),
      ),
      http.post('/api/events/e-1/add-seats', async ({ request }) => {
        const body = (await request.json()) as { seats: number };
        events = events.map((ev) =>
          ev.id === 'e-1'
            ? {
                ...ev,
                seatsAvailable: ev.seatsAvailable + body.seats,
                totalSeats: ev.totalSeats + body.seats,
              }
            : ev,
        );
        return HttpResponse.json(events[0]);
      }),
      http.post('/api/events', async ({ request }) => {
        const body = (await request.json()) as Record<string, unknown>;
        const created: EventItem = {
          id: 'e-2',
          eventCode: String(body.eventCode),
          name: String(body.name),
          description: null,
          venue: String(body.venue),
          category: String(body.category) as EventCategory,
          eventDateTime: String(body.eventDateTime),
          ticketPrice: Number(body.ticketPrice),
          seatsAvailable: Number(body.seatsAvailable),
          totalSeats: Number(body.seatsAvailable),
          soldOut: false,
          started: false,
          createdAt: '2026-12-12T10:00:00Z',
          updatedAt: '2026-12-12T10:00:00Z',
        };
        events = [...events, created];
        return HttpResponse.json(created, { status: 201 });
      }),
      http.delete('/api/events/e-1', () => {
        events = events.filter((ev) => ev.id !== 'e-1');
        return new HttpResponse(null, { status: 204 });
      }),
    );

    renderAdminConsole();

    expect(await screen.findByText('CraftConf')).toBeInTheDocument();

    // Add 50 seats
    await user.click(screen.getByRole('button', { name: /add seats for craftconf/i }));
    await user.click(screen.getByRole('button', { name: /add 50 seats/i }));
    expect(await screen.findByText('150/150')).toBeInTheDocument();

    // Create event
    await user.click(screen.getByRole('button', { name: /create event/i }));
    const createDialog = await screen.findByRole('dialog');
    await user.type(within(createDialog).getByLabelText(/event code/i), 'EVT-NEW-9');
    await user.type(within(createDialog).getByLabelText(/event name/i), 'Jazz Evening');
    await user.type(within(createDialog).getByLabelText(/venue/i), 'Blue Hall');
    await user.click(within(createDialog).getByRole('button', { name: /^create event$/i }));

    expect(await screen.findByText('Jazz Evening')).toBeInTheDocument();

    // Delete CraftConf
    await user.click(screen.getByRole('button', { name: /delete craftconf/i }));
    await user.click(screen.getByRole('button', { name: /^delete event$/i }));

    await waitFor(() => {
      expect(screen.queryByText('CraftConf')).not.toBeInTheDocument();
    });
  });

  it('rejects blank ticket price, invalid seat counts, omits seats on edit, and paginates server totals', async () => {
    const user = userEvent.setup();
    let capturedEditBody: Record<string, unknown> | null = null;
    const requestedPages: number[] = [];

    const page0Event: EventItem = {
      id: 'e-1',
      eventCode: 'EVT-CONF-1',
      name: 'CraftConf Page 1',
      description: 'Tech summit',
      venue: 'Pune',
      category: 'CONFERENCE',
      eventDateTime: '2027-04-10T09:00:00Z',
      ticketPrice: 120,
      seatsAvailable: 40,
      totalSeats: 100,
      soldOut: false,
      started: false,
      createdAt: '2026-12-12T10:00:00Z',
      updatedAt: '2026-12-12T10:00:00Z',
    };
    const page1Event: EventItem = {
      ...page0Event,
      id: 'e-2',
      eventCode: 'EVT-CONF-2',
      name: 'CraftConf Page 2',
      seatsAvailable: 0,
      soldOut: true,
    };

    server.use(
      http.get('/api/admin/events', ({ request }) => {
        const url = new URL(request.url);
        const page = Number(url.searchParams.get('page') ?? '0');
        requestedPages.push(page);
        return HttpResponse.json({
          content: page === 0 ? [page0Event] : [page1Event],
          page,
          size: 20,
          totalElements: 21,
          totalPages: 2,
          first: page === 0,
          last: page === 1,
        });
      }),
      http.get('/api/admin/events/summary', () =>
        HttpResponse.json({
          totalEvents: 21,
          totalAvailableSeats: 450,
          soldOutEvents: 3,
        }),
      ),
      http.put('/api/events/e-1', async ({ request }) => {
        capturedEditBody = (await request.json()) as Record<string, unknown>;
        return HttpResponse.json({ ...page0Event, name: String(capturedEditBody.name) });
      }),
    );

    renderAdminConsole();

    expect(await screen.findByText('CraftConf Page 1')).toBeInTheDocument();
    // Server-wide totals reflected cleanly even when page 0 holds 1 item
    expect(screen.getByText('21')).toBeInTheDocument();
    expect(screen.getByText('450')).toBeInTheDocument();

    // Navigate to page 2
    await user.click(screen.getByRole('button', { name: /next/i }));
    expect(await screen.findByText('CraftConf Page 2')).toBeInTheDocument();
    expect(requestedPages).toContain(1);

    // Navigate back to page 1 and validate AddSeatsModal preserves invalid numeric values
    await user.click(screen.getByRole('button', { name: /previous/i }));
    expect(await screen.findByText('CraftConf Page 1')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /add seats for craftconf page 1/i }));
    const addDialog = await screen.findByRole('dialog');
    const seatsInput = within(addDialog).getByLabelText(/seats to add/i);
    await user.clear(seatsInput);
    await user.type(seatsInput, '2.5');
    expect(seatsInput).toHaveValue('2.5');
    expect(within(addDialog).getByRole('alert')).toHaveTextContent(/positive whole number/i);
    expect(within(addDialog).getByRole('button', { name: /add 0 seats/i })).toBeDisabled();
    await user.click(within(addDialog).getByRole('button', { name: /cancel/i }));

    // Edit modal preserves read-only inventory and omits seatsAvailable from PUT payload
    await user.click(screen.getByRole('button', { name: /edit craftconf page 1/i }));
    const editDialog = await screen.findByRole('dialog');
    expect(within(editDialog).getByText('40 / 100 available')).toBeInTheDocument();
    const priceInput = within(editDialog).getByLabelText(/ticket price/i);
    await user.clear(priceInput);
    await user.click(within(editDialog).getByRole('button', { name: /save changes/i }));
    expect(await within(editDialog).findByText(/ticket price is required/i)).toBeInTheDocument();

    await user.type(priceInput, '125.50');
    const nameInput = within(editDialog).getByLabelText(/event name/i);
    await user.clear(nameInput);
    await user.type(nameInput, 'CraftConf Updated');
    await user.click(within(editDialog).getByRole('button', { name: /save changes/i }));

    await waitFor(() => expect(capturedEditBody).not.toBeNull());
    expect(capturedEditBody!['seatsAvailable']).toBeUndefined();
    expect(capturedEditBody!['ticketPrice']).toBe(125.5);
  });
});
