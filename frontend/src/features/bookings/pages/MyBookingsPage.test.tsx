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
          size: 50,
          totalElements: 2,
          totalPages: 1,
          first: true,
          last: true,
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
});
