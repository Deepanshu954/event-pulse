import { CalendarClock, MapPin, ReceiptText, XCircle } from 'lucide-react';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { Card } from '@/components/ui/Card';
import { formatCurrency, formatEventDate } from '@/lib/formatters';
import type { BookingItem } from '@/features/bookings/types/booking';

interface BookingCardProps {
  booking: BookingItem;
  onCancelClick: (booking: BookingItem) => void;
}

export function BookingCard({ booking, onCancelClick }: BookingCardProps) {
  const isConfirmed = booking.status === 'CONFIRMED';

  return (
    <Card className="p-5 hover:shadow-md">
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-start">
        <div className="space-y-2">
          <div className="flex flex-wrap items-center gap-2">
            <span className="inline-flex items-center gap-1.5 rounded-md bg-slate-100 px-2.5 py-1 font-mono text-xs font-semibold text-slate-700">
              <ReceiptText className="h-3.5 w-3.5 text-slate-500" />
              {booking.bookingReference}
            </span>
            <Badge tone={isConfirmed ? 'emerald' : 'slate'}>{booking.status}</Badge>
            <Badge tone="indigo">{booking.category}</Badge>
            {booking.eventDeleted && <Badge tone="amber">Event Archived</Badge>}
          </div>

          <h3 className="text-lg font-bold text-slate-900">{booking.eventName}</h3>

          <div className="flex flex-wrap gap-x-5 gap-y-1 text-sm text-slate-600">
            <span className="inline-flex items-center gap-1.5">
              <CalendarClock className="h-4 w-4 text-indigo-600" />
              {formatEventDate(booking.eventDateTime)}
            </span>
            <span className="inline-flex items-center gap-1.5">
              <MapPin className="h-4 w-4 text-slate-400" />
              {booking.venue}
            </span>
          </div>

          <p className="text-xs text-slate-500">
            Booked on {formatEventDate(booking.bookedAt)}
            {booking.cancelledAt ? ` • Cancelled on ${formatEventDate(booking.cancelledAt)}` : ''}
          </p>
        </div>

        <div className="flex shrink-0 flex-row items-center justify-between gap-4 border-t border-slate-100 pt-3 sm:flex-col sm:items-end sm:border-t-0 sm:pt-0">
          <div className="sm:text-right">
            <p className="text-xs text-slate-500">
              {booking.tickets} {booking.tickets === 1 ? 'ticket' : 'tickets'} ×{' '}
              <span className="font-mono">{formatCurrency(booking.unitPrice)}</span>
            </p>
            <p className="font-mono text-xl font-extrabold text-slate-900">
              {formatCurrency(booking.totalPrice)}
            </p>
          </div>

          {booking.cancellable && (
            <Button
              variant="outline"
              size="sm"
              className="border-red-200 text-red-600 hover:bg-red-50 hover:text-red-700"
              onClick={() => onCancelClick(booking)}
              aria-label={`Cancel booking ${booking.bookingReference}`}
            >
              <XCircle className="h-4 w-4" />
              Cancel Booking
            </Button>
          )}
        </div>
      </div>
    </Card>
  );
}
