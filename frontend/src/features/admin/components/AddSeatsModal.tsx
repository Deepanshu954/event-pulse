import { useState } from 'react';
import { PlusCircle } from 'lucide-react';
import { toast } from 'sonner';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/Input';
import { ErrorBanner } from '@/components/feedback/FeedbackStates';
import { useAddSeatsMutation } from '@/features/admin/hooks/useAdminEvents';
import { extractApiErrorMessage } from '@/lib/apiClient';
import { validatePositiveWholeInteger } from '@/lib/validation';
import type { EventItem } from '@/features/events/types/event';

interface AddSeatsModalProps {
  event: EventItem | null;
  onClose: () => void;
}

export function AddSeatsModal({ event, onClose }: AddSeatsModalProps) {
  if (!event) {
    return null;
  }

  return <AddSeatsDialog key={event.id} event={event} onClose={onClose} />;
}

const MAX_SEATS_ADD = 1_000_000;

function validateSeatsInput(rawValue: string) {
  const { parsedValue, validationError } = validatePositiveWholeInteger(rawValue, {
    emptyMessage: 'Please enter how many seats to add.',
    invalidMessage: 'Seats to add must be a positive whole number.',
    minMessage: 'Please enter at least 1 seat.',
    maxValue: MAX_SEATS_ADD,
    maxMessage: 'Seats to add cannot exceed 1,000,000.',
  });
  return { parsedSeats: parsedValue, validationError };
}

function AddSeatsDialog({ event, onClose }: { event: EventItem; onClose: () => void }) {
  const [seatsInput, setSeatsInput] = useState('50');
  const [serverError, setServerError] = useState<string | null>(null);
  const addSeatsMutation = useAddSeatsMutation();

  const { parsedSeats, validationError } = validateSeatsInput(seatsInput);
  const isValid = parsedSeats !== null && validationError === null;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (parsedSeats === null || validationError) {
      setServerError(validationError ?? 'Please enter a whole number of at least 1 seat.');
      return;
    }
    setServerError(null);
    try {
      const updated = await addSeatsMutation.mutateAsync({
        id: event.id,
        payload: { seats: parsedSeats },
      });
      toast.success(
        `Added ${parsedSeats} seats to ${updated.name}. Total available: ${updated.seatsAvailable}`,
      );
      onClose();
    } catch (error) {
      setServerError(extractApiErrorMessage(error, 'Unable to add seats.'));
    }
  };

  return (
    <Modal
      open
      onClose={onClose}
      title={`Add Seats — ${event.name}`}
      subtitle={`Current inventory: ${event.seatsAvailable} / ${event.totalSeats} seats available`}
    >
      <form onSubmit={handleSubmit} className="space-y-4">
        {serverError && <ErrorBanner message={serverError} />}

        <div className="flex flex-wrap gap-2">
          {[10, 25, 50, 100].map((preset) => (
            <Button
              key={preset}
              type="button"
              variant={parsedSeats === preset ? 'primary' : 'outline'}
              size="sm"
              onClick={() => {
                setSeatsInput(String(preset));
                setServerError(null);
              }}
            >
              +{preset} seats
            </Button>
          ))}
        </div>

        <Input
          label="Seats to add"
          type="text"
          inputMode="numeric"
          value={seatsInput}
          error={validationError ?? undefined}
          onChange={(e) => {
            setSeatsInput(e.target.value);
            setServerError(null);
          }}
        />

        <div className="flex justify-end gap-3 pt-1">
          <Button variant="outline" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" isLoading={addSeatsMutation.isPending} disabled={!isValid}>
            <PlusCircle className="h-4 w-4" />
            Add {isValid ? parsedSeats : 0} Seats
          </Button>
        </div>
      </form>
    </Modal>
  );
}
