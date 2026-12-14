import { useRef, useState } from 'react';
import { Minus, Plus, TicketCheck } from 'lucide-react';
import { toast } from 'sonner';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { ErrorBanner } from '@/components/feedback/FeedbackStates';
import { useBookTicketsMutation } from '@/features/events/hooks/useEventsQuery';
import { extractApiErrorMessage } from '@/lib/apiClient';
import { formatCurrency, formatEventDate } from '@/lib/formatters';
import { validatePositiveWholeInteger } from '@/lib/validation';
import type { EventItem } from '@/features/events/types/event';

interface BookTicketsModalProps {
  event: EventItem | null;
  onClose: () => void;
}

function generateIdempotencyKey(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `bk-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
}

function validateTicketInput(rawValue: string, maxSeats: number) {
  const { parsedValue, validationError } = validatePositiveWholeInteger(rawValue, {
    emptyMessage: 'Please enter how many tickets to book.',
    invalidMessage: `Please enter a whole number between 1 and ${maxSeats}.`,
    minMessage: 'Please enter at least 1 ticket.',
    maxValue: maxSeats,
    maxMessage: `Only ${maxSeats} seat(s) are currently available.`,
  });
  return { parsedTickets: parsedValue, validationError };
}

export function BookTicketsModal({ event, onClose }: BookTicketsModalProps) {
  if (!event) {
    return null;
  }

  return <BookTicketsDialog key={event.id} event={event} onClose={onClose} />;
}

function BookTicketsDialog({ event, onClose }: { event: EventItem; onClose: () => void }) {
  const [ticketsInput, setTicketsInput] = useState('1');
  const [serverError, setServerError] = useState<string | null>(null);
  const idempotencyKeyRef = useRef<string>(generateIdempotencyKey());
  const bookMutation = useBookTicketsMutation();

  const maxSeats = event.seatsAvailable;
  const { parsedTickets, validationError } = validateTicketInput(ticketsInput, maxSeats);
  const totalPrice = parsedTickets !== null ? event.ticketPrice * parsedTickets : 0;
  const isValidCount = parsedTickets !== null && validationError === null;

  const updateTicketsValue = (nextValue: string) => {
    setTicketsInput(nextValue);
    setServerError(null);
    idempotencyKeyRef.current = generateIdempotencyKey();
  };

  const handleConfirm = async () => {
    if (parsedTickets === null || validationError) {
      setServerError(validationError ?? `Please select a whole number between 1 and ${maxSeats}.`);
      return;
    }
    setServerError(null);
    try {
      const booking = await bookMutation.mutateAsync({
        eventId: event.id,
        tickets: parsedTickets,
        idempotencyKey: idempotencyKeyRef.current,
      });
      toast.success(
        `Confirmed ${booking.tickets} ticket(s) — Reference ${booking.bookingReference}`,
      );
      onClose();
    } catch (error) {
      setServerError(extractApiErrorMessage(error, 'Unable to complete booking.'));
    }
  };

  const errorId = 'ticket-quantity-error';

  return (
    <Modal
      open
      onClose={onClose}
      title={`Book Tickets — ${event.name}`}
      subtitle={`${event.venue} • ${formatEventDate(event.eventDateTime)}`}
    >
      <div className="space-y-5">
        {serverError && <ErrorBanner message={serverError} />}

        <div className="rounded-xl border border-slate-200 bg-slate-50 p-4">
          <div className="flex items-center justify-between text-sm">
            <span className="text-slate-600">Ticket price</span>
            <span className="font-mono font-semibold text-slate-900">
              {formatCurrency(event.ticketPrice)}
            </span>
          </div>
          <div className="mt-1.5 flex items-center justify-between text-sm">
            <span className="text-slate-600">Seats remaining</span>
            <span className="font-semibold text-emerald-700">{maxSeats}</span>
          </div>
        </div>

        <div>
          <label
            htmlFor="ticket-quantity-input"
            className="block text-sm font-medium text-slate-700"
          >
            Number of tickets
          </label>
          <div className="mt-2 flex items-center gap-3">
            <Button
              variant="outline"
              size="md"
              aria-label="Decrease tickets"
              disabled={parsedTickets === null || parsedTickets <= 1}
              onClick={() =>
                updateTicketsValue(String(Math.max(1, (parsedTickets ?? 1) - 1)))
              }
            >
              <Minus className="h-4 w-4" />
            </Button>

            <input
              id="ticket-quantity-input"
              type="text"
              inputMode="numeric"
              aria-invalid={Boolean(validationError)}
              aria-describedby={validationError ? errorId : undefined}
              value={ticketsInput}
              onChange={(e) => updateTicketsValue(e.target.value)}
              className="h-10 w-24 rounded-lg border border-slate-200 text-center font-mono text-base font-semibold text-slate-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-600"
            />

            <Button
              variant="outline"
              size="md"
              aria-label="Increase tickets"
              disabled={parsedTickets !== null && parsedTickets >= maxSeats}
              onClick={() =>
                updateTicketsValue(String(Math.min(maxSeats, (parsedTickets ?? 0) + 1)))
              }
            >
              <Plus className="h-4 w-4" />
            </Button>
          </div>
          {validationError && (
            <p id={errorId} role="alert" className="mt-1.5 text-xs font-medium text-red-600">
              {validationError}
            </p>
          )}
        </div>

        <div className="flex items-center justify-between rounded-xl border border-indigo-100 bg-indigo-50/70 px-4 py-3">
          <span className="text-sm font-semibold text-indigo-950">Total Amount</span>
          <span className="font-mono text-xl font-extrabold text-indigo-700">
            {formatCurrency(totalPrice)}
          </span>
        </div>

        <div className="flex justify-end gap-3 pt-1">
          <Button variant="outline" onClick={onClose}>
            Cancel
          </Button>
          <Button
            onClick={handleConfirm}
            isLoading={bookMutation.isPending}
            disabled={!isValidCount}
          >
            <TicketCheck className="h-4 w-4" />
            Confirm Booking
          </Button>
        </div>
      </div>
    </Modal>
  );
}
