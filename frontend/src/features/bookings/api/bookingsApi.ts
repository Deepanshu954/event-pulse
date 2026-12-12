import { apiClient } from '@/lib/apiClient';
import type { PageResponse } from '@/features/auth/types/auth';
import type { BookingItem } from '@/features/bookings/types/booking';

export const bookingsApi = {
  async bookTickets(eventId: string, tickets: number): Promise<BookingItem> {
    const { data } = await apiClient.post<BookingItem>(`/api/events/${eventId}/book`, { tickets });
    return data;
  },

  async getMyBookings(page = 0, size = 50): Promise<PageResponse<BookingItem>> {
    const { data } = await apiClient.get<PageResponse<BookingItem>>('/api/bookings/me', {
      params: { page, size, sort: 'bookedAt,desc' },
    });
    return data;
  },

  async cancelBooking(bookingId: string): Promise<BookingItem> {
    const { data } = await apiClient.post<BookingItem>(`/api/bookings/${bookingId}/cancel`);
    return data;
  },
};
