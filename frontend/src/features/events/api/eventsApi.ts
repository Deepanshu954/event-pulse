import { apiClient } from '@/lib/apiClient';
import type { PageResponse } from '@/features/auth/types/auth';
import type {
  AddSeatsPayload,
  AdminEventSummary,
  CreateEventPayload,
  EventItem,
  EventSearchFilters,
  UpdateEventPayload,
} from '@/features/events/types/event';

const DATE_ONLY_PATTERN = /^(\d{4})-(\d{2})-(\d{2})$/;
const PURE_DIGITS_PATTERN = /^\d+$/;

function parseCalendarDate(
  trimmed: string,
  hours: number,
  minutes: number,
  seconds: number,
  ms: number,
): string | undefined {
  const match = DATE_ONLY_PATTERN.exec(trimmed);
  if (match) {
    const year = Number(match[1]);
    const month = Number(match[2]) - 1;
    const day = Number(match[3]);
    const candidate = new Date(year, month, day, hours, minutes, seconds, ms);
    if (
      candidate.getFullYear() !== year ||
      candidate.getMonth() !== month ||
      candidate.getDate() !== day
    ) {
      return undefined;
    }
    return candidate.toISOString();
  }
  if (!trimmed || PURE_DIGITS_PATTERN.test(trimmed)) {
    return undefined;
  }
  const parsed = new Date(trimmed);
  return Number.isNaN(parsed.getTime()) ? undefined : parsed.toISOString();
}

export function normalizeStartDateParam(dateStr?: string): string | undefined {
  if (!dateStr) return undefined;
  return parseCalendarDate(dateStr.trim(), 0, 0, 0, 0);
}

export function normalizeEndDateParam(dateStr?: string): string | undefined {
  if (!dateStr) return undefined;
  return parseCalendarDate(dateStr.trim(), 23, 59, 59, 999);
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

  async listAdminEvents(includePast = true, page = 0, size = 20): Promise<PageResponse<EventItem>> {
    const { data } = await apiClient.get<PageResponse<EventItem>>('/api/admin/events', {
      params: { includePast, page, size, sort: 'eventDateTime,asc' },
    });
    return data;
  },

  async getAdminEventsSummary(includePast = true): Promise<AdminEventSummary> {
    const { data } = await apiClient.get<AdminEventSummary>('/api/admin/events/summary', {
      params: { includePast },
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
