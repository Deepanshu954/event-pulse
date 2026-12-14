import type { EventCategory } from '@/features/events/types/event';

export type BookingStatus = 'CONFIRMED' | 'CANCELLED';

export interface BookingItem {
  id: string;
  bookingReference: string;
  eventId: string;
  eventCode: string;
  eventName: string;
  venue: string;
  category: EventCategory;
  eventDateTime: string;
  eventDeleted: boolean;
  tickets: number;
  unitPrice: number;
  totalPrice: number;
  status: BookingStatus;
  bookedAt: string;
  cancelledAt: string | null;
  cancellable: boolean;
}

export interface BookingSummary {
  confirmedOrders: number;
  activeTicketsHeld: number;
  totalConfirmedSpend: number;
}
