import { useEffect, useMemo, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { CalendarX2, ChevronLeft, ChevronRight, Sparkles } from 'lucide-react';
import { EventCard } from '@/features/events/components/EventCard';
import { EventFilterBar } from '@/features/events/components/EventFilterBar';
import { BookTicketsModal } from '@/features/events/components/BookTicketsModal';
import { useEventsQuery } from '@/features/events/hooks/useEventsQuery';
import { EmptyState, ErrorBanner, PageSkeleton } from '@/components/feedback/FeedbackStates';
import { Button } from '@/components/ui/Button';
import { extractApiErrorMessage } from '@/lib/apiClient';
import type { EventCategory, EventItem, EventSearchFilters } from '@/features/events/types/event';

export default function EventsDashboardPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const [selectedEvent, setSelectedEvent] = useState<EventItem | null>(null);

  const page = Number.parseInt(searchParams.get('page') ?? '0', 10) || 0;

  const filters: EventSearchFilters = useMemo(
    () => ({
      name: searchParams.get('name') ?? '',
      venue: searchParams.get('venue') ?? '',
      category: (searchParams.get('category') as EventCategory | '') ?? '',
      dateFrom: searchParams.get('dateFrom') ?? '',
      dateTo: searchParams.get('dateTo') ?? '',
      minPrice: searchParams.get('minPrice') ?? '',
      maxPrice: searchParams.get('maxPrice') ?? '',
    }),
    [searchParams],
  );

  const committedKey = useMemo(
    () =>
      JSON.stringify([
        filters.name ?? '',
        filters.venue ?? '',
        filters.category ?? '',
        filters.dateFrom ?? '',
        filters.dateTo ?? '',
        filters.minPrice ?? '',
        filters.maxPrice ?? '',
      ]),
    [filters],
  );

  const [draftText, setDraftText] = useState<{
    committedKey: string;
    values: Pick<EventSearchFilters, 'name' | 'venue' | 'minPrice' | 'maxPrice'>;
  } | null>(null);
  const debounceTimerRef = useRef<number | null>(null);

  useEffect(
    () => () => {
      if (debounceTimerRef.current !== null) {
        window.clearTimeout(debounceTimerRef.current);
      }
    },
    [],
  );

  const displayedFilters: EventSearchFilters =
    draftText && draftText.committedKey === committedKey
      ? { ...filters, ...draftText.values }
      : filters;

  const { data, isLoading, isError, error, refetch } = useEventsQuery(filters, page);

  const commitFilters = (next: EventSearchFilters) => {
    const params = new URLSearchParams();
    if (next.name?.trim()) params.set('name', next.name.trim());
    if (next.venue?.trim()) params.set('venue', next.venue.trim());
    if (next.category) params.set('category', next.category);
    if (next.dateFrom) params.set('dateFrom', next.dateFrom);
    if (next.dateTo) params.set('dateTo', next.dateTo);
    if (next.minPrice) params.set('minPrice', next.minPrice);
    if (next.maxPrice) params.set('maxPrice', next.maxPrice);
    setSearchParams(params, { replace: true });
  };

  const updateFilters = (next: EventSearchFilters) => {
    const instantChanged =
      next.category !== displayedFilters.category ||
      next.dateFrom !== displayedFilters.dateFrom ||
      next.dateTo !== displayedFilters.dateTo;

    if (debounceTimerRef.current !== null) {
      window.clearTimeout(debounceTimerRef.current);
      debounceTimerRef.current = null;
    }

    if (instantChanged) {
      setDraftText(null);
      commitFilters(next);
      return;
    }

    setDraftText({
      committedKey,
      values: {
        name: next.name,
        venue: next.venue,
        minPrice: next.minPrice,
        maxPrice: next.maxPrice,
      },
    });
    debounceTimerRef.current = window.setTimeout(() => {
      debounceTimerRef.current = null;
      commitFilters(next);
    }, 250);
  };

  const resetFilters = () => {
    if (debounceTimerRef.current !== null) {
      window.clearTimeout(debounceTimerRef.current);
      debounceTimerRef.current = null;
    }
    setDraftText(null);
    setSearchParams(new URLSearchParams(), { replace: true });
  };

  const setPage = (nextPage: number) => {
    const params = new URLSearchParams(searchParams);
    params.set('page', String(nextPage));
    setSearchParams(params);
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-end">
        <div>
          <span className="inline-flex items-center gap-1.5 rounded-full bg-indigo-50 px-3 py-1 text-xs font-semibold text-indigo-700">
            <Sparkles className="h-3.5 w-3.5" />
            Live Upcoming Catalog
          </span>
          <h1 className="mt-2 text-2xl font-extrabold tracking-tight text-slate-900 sm:text-3xl">
            Upcoming Events
          </h1>
          <p className="mt-1 text-sm text-slate-500">
            Browse verified upcoming experiences and book guaranteed seats in seconds.
          </p>
        </div>

        {data && (
          <p className="text-sm font-medium text-slate-600">
            Showing <span className="font-bold text-slate-900">{data.totalElements}</span> upcoming{' '}
            {data.totalElements === 1 ? 'event' : 'events'}
          </p>
        )}
      </div>

      <EventFilterBar filters={displayedFilters} onChange={updateFilters} onReset={resetFilters} />

      {isLoading ? (
        <PageSkeleton />
      ) : isError ? (
        <ErrorBanner
          message={extractApiErrorMessage(error, 'Failed to load upcoming events.')}
          onRetry={() => void refetch()}
        />
      ) : !data || data.content.length === 0 ? (
        <EmptyState
          icon={<CalendarX2 className="h-6 w-6" />}
          title="No upcoming events match your search"
          description="Try broadening your price, date, or keyword filters to discover available events."
          action={<Button onClick={resetFilters}>Reset All Filters</Button>}
        />
      ) : (
        <>
          <div className="grid grid-cols-1 gap-6 md:grid-cols-2 xl:grid-cols-3">
            {data.content.map((event) => (
              <EventCard key={event.id} event={event} onBookClick={setSelectedEvent} />
            ))}
          </div>

          {data.totalPages > 1 && (
            <div className="flex items-center justify-between border-t border-slate-200 pt-4">
              <p className="text-sm text-slate-500">
                Page {data.page + 1} of {data.totalPages}
              </p>
              <div className="flex items-center gap-2">
                <Button
                  variant="outline"
                  size="sm"
                  disabled={data.first}
                  onClick={() => setPage(page - 1)}
                >
                  <ChevronLeft className="h-4 w-4" />
                  Previous
                </Button>
                <Button
                  variant="outline"
                  size="sm"
                  disabled={data.last}
                  onClick={() => setPage(page + 1)}
                >
                  Next
                  <ChevronRight className="h-4 w-4" />
                </Button>
              </div>
            </div>
          )}
        </>
      )}

      <BookTicketsModal event={selectedEvent} onClose={() => setSelectedEvent(null)} />
    </div>
  );
}
