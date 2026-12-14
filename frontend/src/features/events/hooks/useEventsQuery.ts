import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import type { PageResponse } from '@/features/auth/types/auth';
import { eventsApi } from '@/features/events/api/eventsApi';
import { bookingsApi } from '@/features/bookings/api/bookingsApi';
import type { EventItem, EventSearchFilters } from '@/features/events/types/event';

export const eventQueryKeys = {
  all: ['events'] as const,
  list: (filters: EventSearchFilters, page: number) =>
    ['events', 'list', filters, page] as const,
  admin: (includePast: boolean, page = 0) => ['events', 'admin', includePast, page] as const,
  adminSummary: (includePast: boolean) => ['events', 'admin', 'summary', includePast] as const,
};

function hasActiveFilters(filters: EventSearchFilters): boolean {
  return Boolean(
    filters.name?.trim() ||
      filters.venue?.trim() ||
      filters.category ||
      filters.dateFrom ||
      filters.dateTo ||
      (filters.minPrice !== undefined && filters.minPrice !== '') ||
      (filters.maxPrice !== undefined && filters.maxPrice !== ''),
  );
}

export function getSearchFilterValidationError(filters: EventSearchFilters): string | null {
  if (filters.dateFrom && filters.dateTo && filters.dateFrom > filters.dateTo) {
    return 'From Date cannot be after To Date.';
  }
  const hasMin = filters.minPrice !== undefined && filters.minPrice !== '';
  const hasMax = filters.maxPrice !== undefined && filters.maxPrice !== '';
  const minVal = hasMin ? Number(filters.minPrice) : null;
  const maxVal = hasMax ? Number(filters.maxPrice) : null;

  if (minVal !== null && (!Number.isFinite(minVal) || minVal < 0)) {
    return 'Min Price must be a non-negative number.';
  }
  if (maxVal !== null && (!Number.isFinite(maxVal) || maxVal < 0)) {
    return 'Max Price must be a non-negative number.';
  }
  if (minVal !== null && maxVal !== null && minVal > maxVal) {
    return 'Min Price cannot exceed Max Price.';
  }
  return null;
}

export function useEventsQuery(filters: EventSearchFilters, page = 0) {
  const filterError = getSearchFilterValidationError(filters);
  return useQuery({
    queryKey: eventQueryKeys.list(filters, page),
    enabled: filterError === null,
    queryFn: () =>
      hasActiveFilters(filters)
        ? eventsApi.searchUpcoming(filters, page, 12)
        : eventsApi.listUpcoming(page, 12),
  });
}

export function useBookTicketsMutation() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: ({
      eventId,
      tickets,
      idempotencyKey,
    }: {
      eventId: string;
      tickets: number;
      idempotencyKey?: string;
    }) => bookingsApi.bookTickets(eventId, tickets, idempotencyKey),
    onSuccess: (_booking, variables) => {
      queryClient.setQueriesData<PageResponse<EventItem>>(
        { queryKey: eventQueryKeys.all },
        (existing) => {
          if (!existing || !Array.isArray(existing.content)) {
            return existing;
          }
          return {
            ...existing,
            content: existing.content.map((ev) => {
              if (ev.id !== variables.eventId) return ev;
              const nextSeats = Math.max(0, ev.seatsAvailable - variables.tickets);
              return {
                ...ev,
                seatsAvailable: nextSeats,
                soldOut: nextSeats === 0,
              };
            }),
          };
        },
      );
      void queryClient.invalidateQueries({ queryKey: eventQueryKeys.all });
      void queryClient.invalidateQueries({ queryKey: ['bookings'] });
    },
  });
}
