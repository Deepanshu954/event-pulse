import { useState } from 'react';
import { Link } from 'react-router-dom';
import { Ticket } from 'lucide-react';
import { BookingCard } from '@/features/bookings/components/BookingCard';
import { CancelBookingModal } from '@/features/bookings/components/CancelBookingModal';
import { useMyBookingsQuery } from '@/features/bookings/hooks/useBookings';
import { EmptyState, ErrorBanner, PageSkeleton } from '@/components/feedback/FeedbackStates';
import { Button } from '@/components/ui/Button';
import { Card } from '@/components/ui/Card';
import { extractApiErrorMessage } from '@/lib/apiClient';
import { formatCurrency } from '@/lib/formatters';
import type { BookingItem } from '@/features/bookings/types/booking';

export default function MyBookingsPage() {
  const [selectedBooking, setSelectedBooking] = useState<BookingItem | null>(null);
  const { data, isLoading, isError, error, refetch } = useMyBookingsQuery(0);

  const bookings = data?.content ?? [];
  const confirmedBookings = bookings.filter((b) => b.status === 'CONFIRMED');
  const activeTickets = confirmedBookings.reduce((sum, b) => sum + b.tickets, 0);
  const activeSpend = confirmedBookings.reduce((sum, b) => sum + b.totalPrice, 0);

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-extrabold tracking-tight text-slate-900 sm:text-3xl">
          My Bookings
        </h1>
        <p className="mt-1 text-sm text-slate-500">
          Review your confirmed tickets, booking receipts, and manage eligible cancellations.
        </p>
      </div>

      {!isLoading && !isError && bookings.length > 0 && (
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
          <Card className="p-4">
            <p className="text-xs font-semibold uppercase tracking-wider text-slate-500">
              Confirmed Orders
            </p>
            <p className="mt-1 text-2xl font-extrabold text-slate-900">
              {confirmedBookings.length}
            </p>
          </Card>
          <Card className="p-4">
            <p className="text-xs font-semibold uppercase tracking-wider text-slate-500">
              Active Tickets Held
            </p>
            <p className="mt-1 text-2xl font-extrabold text-indigo-600">{activeTickets}</p>
          </Card>
          <Card className="p-4">
            <p className="text-xs font-semibold uppercase tracking-wider text-slate-500">
              Total Confirmed Value
            </p>
            <p className="mt-1 font-mono text-2xl font-extrabold text-emerald-600">
              {formatCurrency(activeSpend)}
            </p>
          </Card>
        </div>
      )}

      {isLoading ? (
        <PageSkeleton />
      ) : isError ? (
        <ErrorBanner
          message={extractApiErrorMessage(error, 'Failed to load your bookings.')}
          onRetry={() => void refetch()}
        />
      ) : bookings.length === 0 ? (
        <EmptyState
          icon={<Ticket className="h-6 w-6" />}
          title="You have no bookings yet"
          description="Explore upcoming concerts, conferences, sports, and theatre events to reserve your seats."
          action={
            <Link to="/events">
              <Button>Browse Upcoming Events</Button>
            </Link>
          }
        />
      ) : (
        <div className="space-y-4">
          {bookings.map((booking) => (
            <BookingCard
              key={booking.id}
              booking={booking}
              onCancelClick={setSelectedBooking}
            />
          ))}
        </div>
      )}

      <CancelBookingModal
        booking={selectedBooking}
        onClose={() => setSelectedBooking(null)}
      />
    </div>
  );
}
