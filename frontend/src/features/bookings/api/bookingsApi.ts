import { apiClient } from '@/lib/apiClient';
import type { PageResponse } from '@/features/auth/types/auth';
import type { BookingItem, BookingSummary } from '@/features/bookings/types/booking';

export const bookingsApi = {
  async bookTickets(
    eventId: string,
    tickets: number,
    idempotencyKey?: string,
  ): Promise<BookingItem> {
    const headers = idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined;
    const { data } = await apiClient.post<BookingItem>(
      `/api/events/${eventId}/book`,
      { tickets },
      { headers },
    );
    return data;
  },

  async getMyBookings(page = 0, size = 20): Promise<PageResponse<BookingItem>> {
    const { data } = await apiClient.get<PageResponse<BookingItem>>('/api/bookings/me', {
      params: { page, size, sort: 'bookedAt,desc' },
    });
    return data;
  },

  async getMyBookingsSummary(): Promise<BookingSummary> {
    const { data } = await apiClient.get<BookingSummary>('/api/bookings/me/summary');
    return data;
  },

  async cancelBooking(bookingId: string): Promise<BookingItem> {
    const { data } = await apiClient.post<BookingItem>(`/api/bookings/${bookingId}/cancel`);
    return data;
  },
};
