import { describe, expect, it, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import { server } from '@/test/mswServer';
import { useAuthStore } from '@/features/auth/store/useAuthStore';
import MyBookingsPage from '@/features/bookings/pages/MyBookingsPage';

function renderBookingsPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <MyBookingsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('MyBookingsPage', () => {
  beforeEach(() => {
    useAuthStore.setState({
      accessToken: 'jwt-token',
      user: { id: 'u-1', fullName: 'Alice', email: 'alice@example.com', role: 'USER' },
      isHydrated: true,
    });
  });

  it('lists bookings, hides cancel button on non-cancellable items, and cancels eligible booking', async () => {
    const user = userEvent.setup();
    let cancelled = false;

    server.use(
      http.get('/api/bookings/me', () =>
        HttpResponse.json({
          content: [
            {
              id: 'b-1',
              bookingReference: 'BK-2026-ACTIVE',
              eventId: 'e-1',
              eventCode: 'EVT-CON-1',
              eventName: 'Symphony Live',
              venue: 'Grand Hall',
              category: 'CONCERT',
              eventDateTime: '2027-03-01T19:00:00Z',
              eventDeleted: false,
              tickets: 2,
              unitPrice: 60,
              totalPrice: 120,
              status: cancelled ? 'CANCELLED' : 'CONFIRMED',
              bookedAt: '2026-12-12T10:00:00Z',
              cancelledAt: cancelled ? '2026-12-12T10:30:00Z' : null,
              cancellable: !cancelled,
            },
            {
              id: 'b-2',
              bookingReference: 'BK-2026-PAST',
              eventId: 'e-2',
              eventCode: 'EVT-OLD-2',
              eventName: 'Past Conference',
              venue: 'Convention Center',
              category: 'CONFERENCE',
              eventDateTime: '2026-11-01T09:00:00Z',
              eventDeleted: false,
              tickets: 1,
              unitPrice: 100,
              totalPrice: 100,
              status: 'CONFIRMED',
              bookedAt: '2026-10-15T10:00:00Z',
              cancelledAt: null,
              cancellable: false,
            },
          ],
          page: 0,
          size: 20,
          totalElements: 2,
          totalPages: 1,
          first: true,
          last: true,
        }),
      ),
      http.get('/api/bookings/me/summary', () =>
        HttpResponse.json({
          confirmedOrders: cancelled ? 1 : 2,
          activeTicketsHeld: cancelled ? 1 : 3,
          totalConfirmedSpend: cancelled ? 100 : 220,
        }),
      ),
      http.post('/api/bookings/b-1/cancel', () => {
        cancelled = true;
        return HttpResponse.json({
          id: 'b-1',
          bookingReference: 'BK-2026-ACTIVE',
          eventId: 'e-1',
          eventCode: 'EVT-CON-1',
          eventName: 'Symphony Live',
          venue: 'Grand Hall',
          category: 'CONCERT',
          eventDateTime: '2027-03-01T19:00:00Z',
          eventDeleted: false,
          tickets: 2,
          unitPrice: 60,
          totalPrice: 120,
          status: 'CANCELLED',
          bookedAt: '2026-12-12T10:00:00Z',
          cancelledAt: '2026-12-12T10:30:00Z',
          cancellable: false,
        });
      }),
    );

    renderBookingsPage();

    expect(await screen.findByText('BK-2026-ACTIVE')).toBeInTheDocument();
    expect(screen.getByText('BK-2026-PAST')).toBeInTheDocument();

    expect(screen.queryByRole('button', { name: /cancel booking bk-2026-past/i })).not.toBeInTheDocument();
    const cancelBtn = screen.getByRole('button', { name: /cancel booking bk-2026-active/i });
    await user.click(cancelBtn);

    expect(await screen.findByRole('dialog')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /confirm cancellation/i }));

    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    expect(await screen.findByText('CANCELLED')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /cancel booking bk-2026-active/i })).not.toBeInTheDocument();
  });

  it('paginates bookings across pages and displays server-side totals and error retry states', async () => {
    const user = userEvent.setup();
    let shouldFail = true;

    server.use(
      http.get('/api/bookings/me', ({ request }) => {
        if (shouldFail) {
          return HttpResponse.json({ detail: 'Database timeout' }, { status: 503 });
        }
        const page = Number(new URL(request.url).searchParams.get('page') ?? '0');
        return HttpResponse.json({
          content: [
            {
              id: `b-${page}`,
              bookingReference: page === 0 ? 'BK-2026-PAGE0' : 'BK-2026-PAGE1',
              eventId: 'e-1',
              eventCode: 'EVT-CON-1',
              eventName: page === 0 ? 'Page Zero Event' : 'Page One Event',
              venue: 'Hall',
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
          ],
          page,
          size: 20,
          totalElements: 25,
          totalPages: 2,
          first: page === 0,
          last: page === 1,
        });
      }),
      http.get('/api/bookings/me/summary', () =>
        HttpResponse.json({
          confirmedOrders: 14,
          activeTicketsHeld: 28,
          totalConfirmedSpend: 1400,
        }),
      ),
    );

    renderBookingsPage();

    expect(await screen.findByText(/database timeout/i)).toBeInTheDocument();
    shouldFail = false;
    await user.click(screen.getByRole('button', { name: /retry/i }));

    expect(await screen.findByText('Page Zero Event')).toBeInTheDocument();
    expect(screen.getByText('14')).toBeInTheDocument();
    expect(screen.getByText('28')).toBeInTheDocument();
    expect(screen.getByText('$1,400.00')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /next/i }));
    expect(await screen.findByText('Page One Event')).toBeInTheDocument();
  });
});
