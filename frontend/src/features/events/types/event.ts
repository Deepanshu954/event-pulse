export const EVENT_CATEGORIES = [
  'CONCERT',
  'CONFERENCE',
  'SPORTS',
  'THEATRE',
  'WORKSHOP',
  'FESTIVAL',
  'OTHER',
] as const;

export type EventCategory = (typeof EVENT_CATEGORIES)[number];

export interface EventItem {
  id: string;
  eventCode: string;
  name: string;
  description: string | null;
  venue: string;
  category: EventCategory;
  eventDateTime: string;
  ticketPrice: number;
  seatsAvailable: number;
  totalSeats: number;
  soldOut: boolean;
  started: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface EventSearchFilters {
  name?: string;
  venue?: string;
  category?: EventCategory | '';
  dateFrom?: string;
  dateTo?: string;
  minPrice?: string;
  maxPrice?: string;
}

export interface CreateEventPayload {
  eventCode: string;
  name: string;
  description?: string;
  venue: string;
  category: EventCategory;
  eventDateTime: string;
  ticketPrice: number;
  seatsAvailable: number;
}

export interface UpdateEventPayload {
  eventCode: string;
  name: string;
  description?: string;
  venue: string;
  category: EventCategory;
  eventDateTime: string;
  ticketPrice: number;
  seatsAvailable?: number;
}

export interface AddSeatsPayload {
  seats: number;
}

export interface AdminEventSummary {
  totalEvents: number;
  totalAvailableSeats: number;
  soldOutEvents: number;
}
