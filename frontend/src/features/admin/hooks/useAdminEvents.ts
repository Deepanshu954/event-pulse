import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { eventsApi } from '@/features/events/api/eventsApi';
import { eventQueryKeys } from '@/features/events/hooks/useEventsQuery';
import type {
  AddSeatsPayload,
  CreateEventPayload,
  UpdateEventPayload,
} from '@/features/events/types/event';

export function useAdminEventsQuery(includePast: boolean) {
  return useQuery({
    queryKey: eventQueryKeys.admin(includePast),
    queryFn: () => eventsApi.listAdminEvents(includePast, 0, 50),
  });
}

export function useCreateEventMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: CreateEventPayload) => eventsApi.createEvent(payload),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: eventQueryKeys.all }),
  });
}

export function useUpdateEventMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, payload }: { id: string; payload: UpdateEventPayload }) =>
      eventsApi.updateEvent(id, payload),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: eventQueryKeys.all }),
  });
}

export function useDeleteEventMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => eventsApi.deleteEvent(id),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: eventQueryKeys.all }),
  });
}

export function useAddSeatsMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, payload }: { id: string; payload: AddSeatsPayload }) =>
      eventsApi.addSeats(id, payload),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: eventQueryKeys.all }),
  });
}
