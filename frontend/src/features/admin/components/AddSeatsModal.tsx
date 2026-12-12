import { useState } from 'react';
import { PlusCircle } from 'lucide-react';
import { toast } from 'sonner';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/Input';
import { ErrorBanner } from '@/components/feedback/FeedbackStates';
import { useAddSeatsMutation } from '@/features/admin/hooks/useAdminEvents';
import { extractApiErrorMessage } from '@/lib/apiClient';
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

function AddSeatsDialog({ event, onClose }: { event: EventItem; onClose: () => void }) {
  const [seats, setSeats] = useState(50);
  const [serverError, setServerError] = useState<string | null>(null);
  const addSeatsMutation = useAddSeatsMutation();

  const isValid = Number.isInteger(seats) && seats >= 1;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!isValid) {
      setServerError('Please enter a whole number of at least 1 seat.');
      return;
    }
    setServerError(null);
    try {
      const updated = await addSeatsMutation.mutateAsync({ id: event.id, payload: { seats } });
      toast.success(`Added ${seats} seats to ${updated.name}. Total available: ${updated.seatsAvailable}`);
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
              variant={seats === preset ? 'primary' : 'outline'}
              size="sm"
              onClick={() => setSeats(preset)}
            >
              +{preset} seats
            </Button>
          ))}
        </div>

        <Input
          label="Seats to add"
          type="number"
          min={1}
          step={1}
          value={seats}
          onChange={(e) => {
            const parsed = Number.parseInt(e.target.value, 10);
            setSeats(Number.isNaN(parsed) ? 0 : parsed);
          }}
        />

        <div className="flex justify-end gap-3 pt-1">
          <Button variant="outline" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" isLoading={addSeatsMutation.isPending} disabled={!isValid}>
            <PlusCircle className="h-4 w-4" />
            Add {isValid ? seats : 0} Seats
          </Button>
        </div>
      </form>
    </Modal>
  );
}
