import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { bookingsApi } from '@/features/bookings/api/bookingsApi';
import { eventQueryKeys } from '@/features/events/hooks/useEventsQuery';

export const bookingQueryKeys = {
  all: ['bookings'] as const,
  me: (page: number) => ['bookings', 'me', page] as const,
};

export function useMyBookingsQuery(page = 0) {
  return useQuery({
    queryKey: bookingQueryKeys.me(page),
    queryFn: () => bookingsApi.getMyBookings(page, 50),
  });
}

export function useCancelBookingMutation() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (bookingId: string) => bookingsApi.cancelBooking(bookingId),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: bookingQueryKeys.all }),
        queryClient.invalidateQueries({ queryKey: eventQueryKeys.all }),
      ]);
    },
  });
}
