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
import { formatCategoryLabel, toDatetimeLocalInput } from '@/lib/formatters';
import { validatePositiveWholeInteger } from '@/lib/validation';
import { EVENT_CATEGORIES, type EventItem } from '@/features/events/types/event';

const PRICE_PATTERN = /^\d+(\.\d{1,2})?$/;

const eventFormSchema = z.object({
  eventCode: z.string().trim().min(2, 'Event code is required').max(40),
  name: z.string().trim().min(2, 'Event name is required').max(180),
  description: z.string().max(2000).optional(),
  venue: z.string().trim().min(2, 'Venue is required').max(180),
  category: z.enum(EVENT_CATEGORIES),
  eventDateTime: z
    .string()
    .min(1, 'Date and time is required')
    .refine((val) => !Number.isNaN(Date.parse(val)), 'Please enter a valid date and time'),
  ticketPrice: z
    .string()
    .trim()
    .min(1, 'Ticket price is required')
    .refine(
      (val) => PRICE_PATTERN.test(val) && Number(val) >= 0,
      'Enter a non-negative price with up to 2 decimals',
    )
    .refine((val) => Number(val) <= 9_999_999_999.99, 'Ticket price exceeds maximum supported value'),
  seatsAvailable: z.string().trim().optional(),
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
    setError,
    formState: { errors, isSubmitting },
  } = useForm<EventFormValues>({
    resolver: zodResolver(eventFormSchema),
    defaultValues: editingEvent
      ? {
          eventCode: editingEvent.eventCode,
          name: editingEvent.name,
          description: editingEvent.description ?? '',
          venue: editingEvent.venue,
          category: editingEvent.category,
          eventDateTime: toDatetimeLocalInput(editingEvent.eventDateTime),
          ticketPrice: editingEvent.ticketPrice.toFixed(2),
          seatsAvailable: String(editingEvent.seatsAvailable),
        }
      : {
          eventCode: '',
          name: '',
          description: '',
          venue: '',
          category: 'CONCERT',
          eventDateTime: defaultFutureDate,
          ticketPrice: '50.00',
          seatsAvailable: '100',
        },
  });

  const onSubmit = async (values: EventFormValues) => {
    setServerError(null);

    const basePayload = {
      eventCode: values.eventCode.trim().toUpperCase(),
      name: values.name.trim(),
      description: values.description?.trim() || undefined,
      venue: values.venue.trim(),
      category: values.category,
      eventDateTime: new Date(values.eventDateTime).toISOString(),
      ticketPrice: Number(values.ticketPrice),
    };

    try {
      if (editingEvent) {
        // Metadata edits omit seatsAvailable to avoid overwriting concurrent reservations.
        await updateMutation.mutateAsync({ id: editingEvent.id, payload: basePayload });
        toast.success(`Updated event ${basePayload.eventCode}`);
      } else {
        const { parsedValue: parsedSeats, validationError } = validatePositiveWholeInteger(
          values.seatsAvailable ?? '',
          {
            emptyMessage: 'Initial seats available is required',
            invalidMessage: 'Seats must be a whole positive integer',
            minMessage: 'Initial seats must be a whole number between 1 and 1,000,000',
            maxValue: 1_000_000,
            maxMessage: 'Initial seats must be a whole number between 1 and 1,000,000',
          },
        );
        if (parsedSeats === null || validationError) {
          setError('seatsAvailable', {
            message: validationError ?? 'Seats must be a whole positive integer',
          });
          return;
        }
        await createMutation.mutateAsync({ ...basePayload, seatsAvailable: parsedSeats });
        toast.success(`Created event ${basePayload.eventCode}`);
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
                {formatCategoryLabel(category)}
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
            type="text"
            inputMode="decimal"
            placeholder="50.00"
            error={errors.ticketPrice?.message}
            {...register('ticketPrice')}
          />

          {isEdit && editingEvent ? (
            <div className="space-y-1.5">
              <span className="block text-sm font-medium text-slate-700">
                Current Seat Inventory
              </span>
              <div className="flex h-10 items-center justify-between rounded-lg border border-slate-200 bg-slate-50 px-3 font-mono text-sm font-semibold text-slate-700">
                <span>
                  {editingEvent.seatsAvailable} / {editingEvent.totalSeats} available
                </span>
              </div>
              <p className="text-xs text-slate-500">
                Use the Add Seats action to expand capacity safely.
              </p>
            </div>
          ) : (
            <Input
              label="Seats Available"
              type="text"
              inputMode="numeric"
              placeholder="100"
              error={errors.seatsAvailable?.message}
              {...register('seatsAvailable')}
            />
          )}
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
