import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import type { PageResponse } from '@/features/auth/types/auth';
import { eventsApi } from '@/features/events/api/eventsApi';
import { eventQueryKeys } from '@/features/events/hooks/useEventsQuery';
import type {
  AddSeatsPayload,
  CreateEventPayload,
  EventItem,
  UpdateEventPayload,
} from '@/features/events/types/event';

export function useAdminEventsQuery(includePast: boolean, page = 0) {
  return useQuery({
    queryKey: eventQueryKeys.admin(includePast, page),
    queryFn: () => eventsApi.listAdminEvents(includePast, page, 20),
  });
}

export function useAdminEventsSummaryQuery(includePast: boolean) {
  return useQuery({
    queryKey: eventQueryKeys.adminSummary(includePast),
    queryFn: () => eventsApi.getAdminEventsSummary(includePast),
  });
}

export function useCreateEventMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: CreateEventPayload) => eventsApi.createEvent(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: eventQueryKeys.all });
    },
  });
}

export function useUpdateEventMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, payload }: { id: string; payload: UpdateEventPayload }) =>
      eventsApi.updateEvent(id, payload),
    onSuccess: (updated) => {
      queryClient.setQueriesData<PageResponse<EventItem>>(
        { queryKey: eventQueryKeys.all },
        (existing) =>
          existing && Array.isArray(existing.content)
            ? {
                ...existing,
                content: existing.content.map((ev) => (ev.id === updated.id ? updated : ev)),
              }
            : existing,
      );
      void queryClient.invalidateQueries({ queryKey: eventQueryKeys.all });
    },
  });
}

export function useDeleteEventMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => eventsApi.deleteEvent(id),
    onSuccess: (_data, deletedId) => {
      queryClient.setQueriesData<PageResponse<EventItem>>(
        { queryKey: eventQueryKeys.all },
        (existing) =>
          existing && Array.isArray(existing.content)
            ? {
                ...existing,
                content: existing.content.filter((ev) => ev.id !== deletedId),
              }
            : existing,
      );
      void queryClient.invalidateQueries({ queryKey: eventQueryKeys.all });
    },
  });
}

export function useAddSeatsMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, payload }: { id: string; payload: AddSeatsPayload }) =>
      eventsApi.addSeats(id, payload),
    onSuccess: (updated) => {
      queryClient.setQueriesData<PageResponse<EventItem>>(
        { queryKey: eventQueryKeys.all },
        (existing) =>
          existing && Array.isArray(existing.content)
            ? {
                ...existing,
                content: existing.content.map((ev) => (ev.id === updated.id ? updated : ev)),
              }
            : existing,
      );
      void queryClient.invalidateQueries({ queryKey: eventQueryKeys.all });
    },
  });
}
