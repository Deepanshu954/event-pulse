import { apiClient } from '@/lib/apiClient';
import type { PageResponse } from '@/features/auth/types/auth';
import type {
  AddSeatsPayload,
  CreateEventPayload,
  EventItem,
  EventSearchFilters,
  UpdateEventPayload,
} from '@/features/events/types/event';

function normalizeStartDateParam(dateStr?: string): string | undefined {
  if (!dateStr) return undefined;
  return dateStr.length === 10 ? `${dateStr}T00:00:00Z` : new Date(dateStr).toISOString();
}

function normalizeEndDateParam(dateStr?: string): string | undefined {
  if (!dateStr) return undefined;
  return dateStr.length === 10 ? `${dateStr}T23:59:59Z` : new Date(dateStr).toISOString();
}

export const eventsApi = {
  async listUpcoming(page = 0, size = 12): Promise<PageResponse<EventItem>> {
    const { data } = await apiClient.get<PageResponse<EventItem>>('/api/events', {
      params: { page, size, sort: 'eventDateTime,asc' },
    });
    return data;
  },

  async searchUpcoming(
    filters: EventSearchFilters,
    page = 0,
    size = 12,
  ): Promise<PageResponse<EventItem>> {
    const params: Record<string, string | number> = {
      page,
      size,
      sort: 'eventDateTime,asc',
    };
    if (filters.name?.trim()) params.name = filters.name.trim();
    if (filters.venue?.trim()) params.venue = filters.venue.trim();
    if (filters.category) params.category = filters.category;
    const isoFrom = normalizeStartDateParam(filters.dateFrom);
    const isoTo = normalizeEndDateParam(filters.dateTo);
    if (isoFrom) params.dateFrom = isoFrom;
    if (isoTo) params.dateTo = isoTo;
    if (filters.minPrice !== undefined && filters.minPrice !== '') {
      params.minPrice = Number(filters.minPrice);
    }
    if (filters.maxPrice !== undefined && filters.maxPrice !== '') {
      params.maxPrice = Number(filters.maxPrice);
    }

    const { data } = await apiClient.get<PageResponse<EventItem>>('/api/events/search', { params });
    return data;
  },

  async listAdminEvents(includePast = true, page = 0, size = 50): Promise<PageResponse<EventItem>> {
    const { data } = await apiClient.get<PageResponse<EventItem>>('/api/admin/events', {
      params: { includePast, page, size, sort: 'eventDateTime,asc' },
    });
    return data;
  },

  async createEvent(payload: CreateEventPayload): Promise<EventItem> {
    const { data } = await apiClient.post<EventItem>('/api/events', payload);
    return data;
  },

  async updateEvent(id: string, payload: UpdateEventPayload): Promise<EventItem> {
    const { data } = await apiClient.put<EventItem>(`/api/events/${id}`, payload);
    return data;
  },

  async deleteEvent(id: string): Promise<void> {
    await apiClient.delete(`/api/events/${id}`);
  },

  async addSeats(id: string, payload: AddSeatsPayload): Promise<EventItem> {
    const { data } = await apiClient.post<EventItem>(`/api/events/${id}/add-seats`, payload);
    return data;
  },
};
