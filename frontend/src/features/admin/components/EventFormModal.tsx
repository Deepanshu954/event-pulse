import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { toast } from 'sonner';
import { Modal } from '@/components/ui/Modal';
import { Input } from '@/components/ui/Input';
import { Select } from '@/components/ui/Select';
import { Button } from '@/components/ui/Button';
import { ErrorBanner } from '@/components/feedback/FeedbackStates';
import {
  useCreateEventMutation,
  useUpdateEventMutation,
} from '@/features/admin/hooks/useAdminEvents';
import { extractApiErrorMessage } from '@/lib/apiClient';
import { toDatetimeLocalInput } from '@/lib/formatters';
import { EVENT_CATEGORIES, type EventItem } from '@/features/events/types/event';

const eventFormSchema = z.object({
  eventCode: z.string().trim().min(2, 'Event code is required').max(40),
  name: z.string().trim().min(2, 'Event name is required').max(180),
  description: z.string().max(2000).optional(),
  venue: z.string().trim().min(2, 'Venue is required').max(180),
  category: z.enum(EVENT_CATEGORIES),
  eventDateTime: z.string().min(1, 'Date and time is required'),
  ticketPrice: z.coerce.number().min(0, 'Ticket price cannot be negative'),
  seatsAvailable: z.coerce.number().int('Must be a whole number').min(0, 'Seats cannot be negative'),
});

type EventFormValues = z.infer<typeof eventFormSchema>;

interface EventFormModalProps {
  open: boolean;
  editingEvent: EventItem | null;
  onClose: () => void;
}

export function EventFormModal({ open, editingEvent, onClose }: EventFormModalProps) {
  if (!open) {
    return null;
  }

  return (
    <EventFormDialog
      key={editingEvent ? editingEvent.id : 'create'}
      editingEvent={editingEvent}
      onClose={onClose}
    />
  );
}

function getDefaultFutureDate(): string {
  return toDatetimeLocalInput(new Date(Date.now() + 7 * 24 * 60 * 60 * 1000).toISOString());
}

function EventFormDialog({
  editingEvent,
  onClose,
}: {
  editingEvent: EventItem | null;
  onClose: () => void;
}) {
  const isEdit = Boolean(editingEvent);
  const [serverError, setServerError] = useState<string | null>(null);
  const createMutation = useCreateEventMutation();
  const updateMutation = useUpdateEventMutation();
  const [defaultFutureDate] = useState(getDefaultFutureDate);

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<EventFormValues>({
    resolver: zodResolver(eventFormSchema) as never,
    defaultValues: editingEvent
      ? {
          eventCode: editingEvent.eventCode,
          name: editingEvent.name,
          description: editingEvent.description ?? '',
          venue: editingEvent.venue,
          category: editingEvent.category,
          eventDateTime: toDatetimeLocalInput(editingEvent.eventDateTime),
          ticketPrice: editingEvent.ticketPrice,
          seatsAvailable: editingEvent.seatsAvailable,
        }
      : {
          eventCode: '',
          name: '',
          description: '',
          venue: '',
          category: 'CONCERT',
          eventDateTime: defaultFutureDate,
          ticketPrice: 50,
          seatsAvailable: 100,
        },
  });

  const onSubmit = async (values: EventFormValues) => {
    setServerError(null);
    if (!isEdit && values.seatsAvailable < 1) {
      setServerError('Initial seats available must be at least 1.');
      return;
    }

    const payload = {
      eventCode: values.eventCode.trim().toUpperCase(),
      name: values.name.trim(),
      description: values.description?.trim() || undefined,
      venue: values.venue.trim(),
      category: values.category,
      eventDateTime: new Date(values.eventDateTime).toISOString(),
      ticketPrice: Number(values.ticketPrice),
      seatsAvailable: Number(values.seatsAvailable),
    };

    try {
      if (editingEvent) {
        await updateMutation.mutateAsync({ id: editingEvent.id, payload });
        toast.success(`Updated event ${payload.eventCode}`);
      } else {
        await createMutation.mutateAsync(payload);
        toast.success(`Created event ${payload.eventCode}`);
      }
      onClose();
    } catch (error) {
      setServerError(extractApiErrorMessage(error, 'Unable to save event.'));
    }
  };

  return (
    <Modal
      open
      onClose={onClose}
      title={isEdit ? `Edit Event — ${editingEvent?.eventCode}` : 'Create New Event'}
      subtitle="Configure event details, ticket pricing, and initial seat inventory."
      maxWidthClass="max-w-2xl"
    >
      <form onSubmit={handleSubmit(onSubmit)} className="space-y-4" noValidate>
        {serverError && <ErrorBanner message={serverError} />}

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <Input
            label="Event Code"
            placeholder="EVT-CON-901"
            error={errors.eventCode?.message}
            {...register('eventCode')}
          />

          <Select label="Category" error={errors.category?.message} {...register('category')}>
            {EVENT_CATEGORIES.map((category) => (
              <option key={category} value={category}>
                {category.charAt(0) + category.slice(1).toLowerCase()}
              </option>
            ))}
          </Select>
        </div>

        <Input
          label="Event Name"
          placeholder="Neon Symphony Live"
          error={errors.name?.message}
          {...register('name')}
        />

        <div className="space-y-1.5">
          <label htmlFor="event-description" className="block text-sm font-medium text-slate-700">
            Description (optional)
          </label>
          <textarea
            id="event-description"
            rows={3}
            placeholder="Share lineup, highlights, or venue notes..."
            className="block w-full rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-900 placeholder:text-slate-400 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-600"
            {...register('description')}
          />
        </div>

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <Input
            label="Venue"
            placeholder="Grand Arena, Bengaluru"
            error={errors.venue?.message}
            {...register('venue')}
          />

          <Input
            label="Date & Time"
            type="datetime-local"
            error={errors.eventDateTime?.message}
            {...register('eventDateTime')}
          />
        </div>

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <Input
            label="Ticket Price ($)"
            type="number"
            step="0.01"
            min="0"
            error={errors.ticketPrice?.message}
            {...register('ticketPrice')}
          />

          <Input
            label="Seats Available"
            type="number"
            step="1"
            min={isEdit ? 0 : 1}
            error={errors.seatsAvailable?.message}
            {...register('seatsAvailable')}
          />
        </div>

        <div className="flex justify-end gap-3 pt-2">
          <Button variant="outline" onClick={onClose}>
            Cancel
          </Button>
          <Button
            type="submit"
            isLoading={isSubmitting || createMutation.isPending || updateMutation.isPending}
          >
            {isEdit ? 'Save Changes' : 'Create Event'}
          </Button>
        </div>
      </form>
    </Modal>
  );
}
