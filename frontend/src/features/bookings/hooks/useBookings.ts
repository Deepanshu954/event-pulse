import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import type { PageResponse } from '@/features/auth/types/auth';
import { bookingsApi } from '@/features/bookings/api/bookingsApi';
import type { BookingItem } from '@/features/bookings/types/booking';
import { eventQueryKeys } from '@/features/events/hooks/useEventsQuery';

export const bookingQueryKeys = {
  all: ['bookings'] as const,
  me: (page: number) => ['bookings', 'me', page] as const,
  summary: ['bookings', 'me', 'summary'] as const,
};

export function useMyBookingsQuery(page = 0) {
  return useQuery({
    queryKey: bookingQueryKeys.me(page),
    queryFn: () => bookingsApi.getMyBookings(page, 20),
  });
}

export function useMyBookingsSummaryQuery() {
  return useQuery({
    queryKey: bookingQueryKeys.summary,
    queryFn: () => bookingsApi.getMyBookingsSummary(),
  });
}

export function useCancelBookingMutation() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (bookingId: string) => bookingsApi.cancelBooking(bookingId),
    onSuccess: (updatedBooking) => {
      queryClient.setQueriesData<PageResponse<BookingItem>>(
        { queryKey: bookingQueryKeys.all },
        (existing) => {
          if (!existing || !Array.isArray(existing.content)) {
            return existing;
          }
          return {
            ...existing,
            content: existing.content.map((b) =>
              b.id === updatedBooking.id ? updatedBooking : b,
            ),
          };
        },
      );
      void queryClient.invalidateQueries({ queryKey: bookingQueryKeys.all });
      void queryClient.invalidateQueries({ queryKey: eventQueryKeys.all });
    },
  });
}
