import { describe, expect, it, vi, beforeEach } from 'vitest';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { http, HttpResponse } from 'msw';
import { server } from '@/test/mswServer';
import { useAuthStore } from '@/features/auth/store/useAuthStore';
import { BookTicketsModal } from '@/features/events/components/BookTicketsModal';
import { EventFilterBar } from '@/features/events/components/EventFilterBar';
import { AddSeatsModal } from '@/features/admin/components/AddSeatsModal';
import { EventFormModal } from '@/features/admin/components/EventFormModal';
import { PaginationControls } from '@/components/ui/PaginationControls';
import type { EventItem, EventSearchFilters } from '@/features/events/types/event';

const SAMPLE_EVENT: EventItem = {
  id: 'evt-matrix-1',
  eventCode: 'EVT-MTX-1',
  name: 'Distributed Systems Live',
  description: 'Engineering conference',
  venue: 'Main Auditorium',
  category: 'CONFERENCE',
  eventDateTime: '2027-06-15T18:00:00Z',
  ticketPrice: 75,
  seatsAvailable: 10,
  totalSeats: 20,
  soldOut: false,
  started: false,
  createdAt: '2026-12-12T10:00:00Z',
  updatedAt: '2026-12-12T10:00:00Z',
};

function renderWithQuery(ui: React.ReactElement) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return render(<QueryClientProvider client={queryClient}>{ui}</QueryClientProvider>);
}

describe('Modal, Form, Filter & Pagination Interactive UI Matrix', () => {
  beforeEach(() => {
    useAuthStore.setState({
      accessToken: 'jwt-test-token',
      user: { id: 'u-1', fullName: 'Tester', email: 'test@eventpulse.dev', role: 'ADMIN' },
      isHydrated: true,
    });
  });

  const invalidTicketInputs = [
    ['empty', ''],
    ['whitespace', '   '],
    ['zero', '0'],
    ['negative-one', '-1'],
    ['negative-hundred', '-100'],
    ['decimal-half', '1.5'],
    ['decimal-dot-zero', '2.0'],
    ['leading-plus', '+2'],
    ['alpha', 'abc'],
    ['mixed-alpha', '2px'],
    ['scientific', '1e2'],
    ['above-available-11', '11'],
    ['above-available-999', '999'],
  ];

  it.each(invalidTicketInputs)(
    'BookTicketsModal disables submit and renders validation alert for %s (%s)',
    (_label, rawInput) => {
      renderWithQuery(<BookTicketsModal event={SAMPLE_EVENT} onClose={vi.fn()} />);
      const input = screen.getByLabelText(/number of tickets/i);
      fireEvent.change(input, { target: { value: rawInput } });

      expect(screen.getByRole('button', { name: /confirm booking/i })).toBeDisabled();
      expect(screen.getByRole('alert')).toBeInTheDocument();
      expect(screen.getByText('$0.00')).toBeInTheDocument();
    },
  );

  it.each([
    ['1', '$75.00'],
    ['2', '$150.00'],
    ['5', '$375.00'],
    ['10', '$750.00'],
  ])(
    'BookTicketsModal enables submit and calculates exact total %s -> %s',
    (tickets, expectedTotal) => {
      renderWithQuery(<BookTicketsModal event={SAMPLE_EVENT} onClose={vi.fn()} />);
      const input = screen.getByLabelText(/number of tickets/i);
      fireEvent.change(input, { target: { value: tickets } });

      expect(screen.getByRole('button', { name: /confirm booking/i })).toBeEnabled();
      expect(screen.queryByRole('alert')).not.toBeInTheDocument();
      const totalRow = screen.getByText('Total Amount').parentElement!;
      expect(within(totalRow).getByText(expectedTotal)).toBeInTheDocument();
    },
  );

  it('BookTicketsModal displays ProblemDetail 409 error cleanly without closing', async () => {
    const user = userEvent.setup();
    const onClose = vi.fn();
    server.use(
      http.post('/api/events/evt-matrix-1/book', () =>
        HttpResponse.json(
          { status: 409, detail: 'Only 1 seat(s) remaining for event.' },
          { status: 409 },
        ),
      ),
    );

    renderWithQuery(<BookTicketsModal event={SAMPLE_EVENT} onClose={onClose} />);
    await user.click(screen.getByRole('button', { name: /confirm booking/i }));

    expect(await screen.findByText(/only 1 seat\(s\) remaining for event\./i)).toBeInTheDocument();
    expect(onClose).not.toHaveBeenCalled();
  });

  const invalidAddSeatsInputs = [
    ['empty', ''],
    ['whitespace', '   '],
    ['zero', '0'],
    ['negative-one', '-1'],
    ['negative-fifty', '-50'],
    ['decimal-1-5', '1.5'],
    ['decimal-10-0', '10.0'],
    ['alpha', 'ten'],
    ['over-max-1M', '1000001'],
  ];

  it.each(invalidAddSeatsInputs)(
    'AddSeatsModal rejects invalid inventory increment %s (%s)',
    (_label, rawSeats) => {
      renderWithQuery(<AddSeatsModal event={SAMPLE_EVENT} onClose={vi.fn()} />);
      const input = screen.getByLabelText(/seats to add/i);
      fireEvent.change(input, { target: { value: rawSeats } });

      expect(screen.getByRole('button', { name: /add 0 seats/i })).toBeDisabled();
    },
  );

  it.each(['1', '25', '50', '1000000'])(
    'AddSeatsModal accepts valid integer increment %s',
    (validSeats) => {
      renderWithQuery(<AddSeatsModal event={SAMPLE_EVENT} onClose={vi.fn()} />);
      const input = screen.getByLabelText(/seats to add/i);
      fireEvent.change(input, { target: { value: validSeats } });

      expect(
        screen.getByRole('button', { name: new RegExp(`add ${validSeats} seats`, 'i') }),
      ).toBeEnabled();
    },
  );

  const eventFormInvalidCases: Array<[string, { fieldLabel: RegExp; value: string; expectedError: RegExp }]> = [
    ['blank-event-code', { fieldLabel: /event code/i, value: '', expectedError: /event code is required/i }],
    ['short-event-code', { fieldLabel: /event code/i, value: 'X', expectedError: /event code is required/i }],
    ['blank-event-name', { fieldLabel: /event name/i, value: '', expectedError: /event name is required/i }],
    ['blank-venue', { fieldLabel: /venue/i, value: '', expectedError: /venue is required/i }],
    ['blank-ticket-price', { fieldLabel: /ticket price/i, value: '', expectedError: /ticket price is required/i }],
    ['negative-ticket-price', { fieldLabel: /ticket price/i, value: '-5', expectedError: /non-negative price/i }],
    ['three-decimal-price', { fieldLabel: /ticket price/i, value: '10.123', expectedError: /non-negative price/i }],
    ['alpha-ticket-price', { fieldLabel: /ticket price/i, value: 'free', expectedError: /non-negative price/i }],
    ['zero-initial-seats', { fieldLabel: /seats available/i, value: '0', expectedError: /between 1 and 1,000,000/i }],
    ['fractional-initial-seats', { fieldLabel: /seats available/i, value: '12.5', expectedError: /whole positive integer/i }],
  ];

  it.each(eventFormInvalidCases)(
    'EventFormModal blocks submission on invalid input: %s',
    async (_label, { fieldLabel, value, expectedError }) => {
      const user = userEvent.setup();
      renderWithQuery(<EventFormModal open editingEvent={null} onClose={vi.fn()} />);

      // Seed valid baseline values so only the field under test fails
      await user.type(screen.getByLabelText(/event code/i), 'EVT-OK-1');
      await user.type(screen.getByLabelText(/event name/i), 'Valid Summit');
      await user.type(screen.getByLabelText(/venue/i), 'Main Hall');

      const target = screen.getByLabelText(fieldLabel);
      await user.clear(target);
      if (value !== '') {
        await user.type(target, value);
      }

      await user.click(screen.getByRole('button', { name: /create event/i }));
      expect(await screen.findByText(expectedError)).toBeInTheDocument();
    },
  );

  it('EventFormModal edit mode preserves inventory and omits seatsAvailable from PUT payload', async () => {
    const user = userEvent.setup();
    const onClose = vi.fn();
    let capturedBody: Record<string, unknown> | null = null;

    server.use(
      http.put('/api/events/evt-matrix-1', async ({ request }) => {
        capturedBody = (await request.json()) as Record<string, unknown>;
        return HttpResponse.json({ ...SAMPLE_EVENT, name: String(capturedBody.name ?? SAMPLE_EVENT.name) });
      }),
    );

    renderWithQuery(<EventFormModal open editingEvent={SAMPLE_EVENT} onClose={onClose} />);
    expect(screen.queryByLabelText(/seats available/i)).not.toBeInTheDocument();
    expect(screen.getByText(/10 \/ 20 available/i)).toBeInTheDocument();

    const nameInput = screen.getByLabelText(/event name/i);
    await user.clear(nameInput);
    await user.type(nameInput, 'Distributed Systems Updated');
    await user.click(screen.getByRole('button', { name: /save changes/i }));

    await waitFor(() => expect(onClose).toHaveBeenCalledOnce());
    expect(capturedBody).not.toBeNull();
    expect(capturedBody!.seatsAvailable).toBeUndefined();
    expect(capturedBody!.name).toBe('Distributed Systems Updated');
  });

  it.each([
    ['single-page-hidden', 0, 1, true, true, false, false, false],
    ['first-page-of-3', 0, 3, true, false, true, true, false],
    ['middle-page-of-3', 1, 3, false, false, true, false, false],
    ['last-page-of-3', 2, 3, false, true, true, false, true],
  ])(
    'PaginationControls %s renders correct disabled bounds and triggers page changes',
    async (_label, page, totalPages, first, last, visible, prevDisabled, nextDisabled) => {
      const user = userEvent.setup();
      const onPageChange = vi.fn();

      const { container } = render(
        <PaginationControls
          page={page}
          totalPages={totalPages}
          first={first}
          last={last}
          onPageChange={onPageChange}
        />,
      );

      if (!visible) {
        expect(container.firstChild).toBeNull();
        return;
      }

      expect(screen.getByText(`Page ${page + 1} of ${totalPages}`)).toBeInTheDocument();
      const prevBtn = screen.getByRole('button', { name: /previous/i });
      const nextBtn = screen.getByRole('button', { name: /next/i });

      expect(prevBtn).toHaveProperty('disabled', prevDisabled);
      expect(nextBtn).toHaveProperty('disabled', nextDisabled);

      if (!prevDisabled) {
        await user.click(prevBtn);
        expect(onPageChange).toHaveBeenCalledWith(page - 1);
      }
      if (!nextDisabled) {
        await user.click(nextBtn);
        expect(onPageChange).toHaveBeenCalledWith(page + 1);
      }
    },
  );

  it.each<[string, EventSearchFilters, RegExp | null]>([
    ['inverted-dates', { dateFrom: '2027-06-10', dateTo: '2027-06-05' }, /from date cannot be after to date/i],
    ['inverted-prices', { minPrice: '200', maxPrice: '50' }, /min price cannot exceed max price/i],
    ['negative-price', { minPrice: '-5' }, /min price must be a non-negative number/i],
    ['valid-filters', { name: 'Conf', minPrice: '10', maxPrice: '500' }, null],
  ])('EventFilterBar renders inline error for %s and supports Clear Filters', async (_label, filters, errorRegex) => {
    const user = userEvent.setup();
    const onReset = vi.fn();
    render(<EventFilterBar filters={filters} onChange={vi.fn()} onReset={onReset} />);

    if (errorRegex) {
      expect(screen.getByText(errorRegex)).toBeInTheDocument();
    } else {
      expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    }

    await user.click(screen.getByRole('button', { name: /clear filters/i }));
    expect(onReset).toHaveBeenCalledOnce();
  });
});
