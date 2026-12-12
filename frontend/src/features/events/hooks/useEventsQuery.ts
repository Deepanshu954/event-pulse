import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { eventsApi } from '@/features/events/api/eventsApi';
import { bookingsApi } from '@/features/bookings/api/bookingsApi';
import type { EventSearchFilters } from '@/features/events/types/event';

export const eventQueryKeys = {
  all: ['events'] as const,
  list: (filters: EventSearchFilters, page: number) =>
    ['events', 'list', filters, page] as const,
  admin: (includePast: boolean) => ['events', 'admin', includePast] as const,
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

export function useEventsQuery(filters: EventSearchFilters, page = 0) {
  return useQuery({
    queryKey: eventQueryKeys.list(filters, page),
    queryFn: () =>
      hasActiveFilters(filters)
        ? eventsApi.searchUpcoming(filters, page, 12)
        : eventsApi.listUpcoming(page, 12),
  });
}

export function useBookTicketsMutation() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: ({ eventId, tickets }: { eventId: string; tickets: number }) =>
      bookingsApi.bookTickets(eventId, tickets),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: eventQueryKeys.all }),
        queryClient.invalidateQueries({ queryKey: ['bookings'] }),
      ]);
    },
  });
}
