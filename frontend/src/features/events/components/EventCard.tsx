import { CalendarClock, MapPin, Ticket } from 'lucide-react';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { Card } from '@/components/ui/Card';
import { formatCurrency, formatEventDate } from '@/lib/formatters';
import type { EventCategory, EventItem } from '@/features/events/types/event';

const CATEGORY_TONES: Record<
  EventCategory,
  'indigo' | 'sky' | 'emerald' | 'amber' | 'violet' | 'rose' | 'slate'
> = {
  CONCERT: 'indigo',
  CONFERENCE: 'sky',
  SPORTS: 'emerald',
  THEATRE: 'amber',
  WORKSHOP: 'violet',
  FESTIVAL: 'rose',
  OTHER: 'slate',
};

interface EventCardProps {
  event: EventItem;
  onBookClick: (event: EventItem) => void;
}

export function EventCard({ event, onBookClick }: EventCardProps) {
  const isDisabled = event.soldOut || event.started || event.seatsAvailable <= 0;
  const remainingRatio =
    event.totalSeats > 0 ? Math.min(100, Math.round((event.seatsAvailable / event.totalSeats) * 100)) : 0;
  const isLowStock = !isDisabled && event.seatsAvailable <= Math.max(5, Math.floor(event.totalSeats * 0.2));

  let ctaLabel = 'Book Tickets';
  if (event.started) {
    ctaLabel = 'Event Started';
  } else if (event.soldOut || event.seatsAvailable === 0) {
    ctaLabel = 'Sold Out';
  }

  return (
    <Card className="flex h-full flex-col justify-between p-5 hover:shadow-md">
      <div>
        <div className="flex items-center justify-between gap-2">
          <Badge tone={CATEGORY_TONES[event.category]}>{event.category}</Badge>
          <span className="font-mono text-xs font-medium text-slate-500">{event.eventCode}</span>
        </div>

        <h3 className="mt-3 text-lg font-bold leading-snug text-slate-900">{event.name}</h3>
        {event.description && (
          <p className="mt-1.5 line-clamp-2 text-sm text-slate-600">{event.description}</p>
        )}

        <dl className="mt-4 space-y-2 text-sm text-slate-600">
          <div className="flex items-center gap-2">
            <CalendarClock className="h-4 w-4 shrink-0 text-indigo-600" />
            <dd>{formatEventDate(event.eventDateTime)}</dd>
          </div>
          <div className="flex items-center gap-2">
            <MapPin className="h-4 w-4 shrink-0 text-slate-400" />
            <dd className="truncate">{event.venue}</dd>
          </div>
        </dl>
      </div>

      <div className="mt-5 border-t border-slate-100 pt-4">
        <div className="mb-3 flex items-center justify-between text-xs">
          <span className="font-medium text-slate-600">
            {event.seatsAvailable} / {event.totalSeats} seats left
          </span>
          {event.started ? (
            <Badge tone="slate">Started</Badge>
          ) : event.soldOut ? (
            <Badge tone="red">Sold Out</Badge>
          ) : isLowStock ? (
            <Badge tone="amber">Only {event.seatsAvailable} left</Badge>
          ) : (
            <Badge tone="emerald">Available</Badge>
          )}
        </div>

        <div className="mb-4 h-1.5 w-full overflow-hidden rounded-full bg-slate-100">
          <div
            className={`h-full rounded-full transition-all ${
              isDisabled
                ? 'bg-slate-300'
                : isLowStock
                  ? 'bg-amber-500'
                  : 'bg-emerald-500'
            }`}
            style={{ width: `${remainingRatio}%` }}
          />
        </div>

        <div className="flex items-center justify-between gap-3">
          <div>
            <span className="block text-[11px] font-medium uppercase tracking-wider text-slate-400">
              Per Ticket
            </span>
            <span className="font-mono text-lg font-bold text-slate-900">
              {formatCurrency(event.ticketPrice)}
            </span>
          </div>

          <Button
            onClick={() => onBookClick(event)}
            disabled={isDisabled}
            aria-label={`Book tickets for ${event.name}`}
          >
            <Ticket className="h-4 w-4" />
            {ctaLabel}
          </Button>
        </div>
      </div>
    </Card>
  );
}
