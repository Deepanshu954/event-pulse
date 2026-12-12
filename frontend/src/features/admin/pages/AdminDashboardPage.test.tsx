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
      http.get('/api/admin/events', () =>
        HttpResponse.json({
          content: events,
          page: 0,
          size: 50,
          totalElements: events.length,
          totalPages: 1,
          first: true,
          last: true,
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
});
