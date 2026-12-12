import { useState } from 'react';
import { Trash2 } from 'lucide-react';
import { toast } from 'sonner';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { ErrorBanner } from '@/components/feedback/FeedbackStates';
import { useDeleteEventMutation } from '@/features/admin/hooks/useAdminEvents';
import { extractApiErrorMessage } from '@/lib/apiClient';
import type { EventItem } from '@/features/events/types/event';

interface DeleteEventModalProps {
  event: EventItem | null;
  onClose: () => void;
}

export function DeleteEventModal({ event, onClose }: DeleteEventModalProps) {
  if (!event) {
    return null;
  }

  return <DeleteEventDialog key={event.id} event={event} onClose={onClose} />;
}

function DeleteEventDialog({ event, onClose }: { event: EventItem; onClose: () => void }) {
  const [serverError, setServerError] = useState<string | null>(null);
  const deleteMutation = useDeleteEventMutation();

  const handleConfirm = async () => {
    setServerError(null);
    try {
      await deleteMutation.mutateAsync(event.id);
      toast.success(`Deleted event ${event.eventCode}`);
      onClose();
    } catch (error) {
      setServerError(extractApiErrorMessage(error, 'Failed to delete event.'));
    }
  };

  return (
    <Modal open onClose={onClose} title="Delete Event" subtitle={event.eventCode}>
      <div className="space-y-4">
        {serverError && <ErrorBanner message={serverError} />}

        <p className="text-sm text-slate-600">
          Are you sure you want to delete <strong>{event.name}</strong>? It will be removed from
          public upcoming listings while preserving historical booking receipts.
        </p>

        <div className="flex justify-end gap-3 pt-1">
          <Button variant="outline" onClick={onClose}>
            Cancel
          </Button>
          <Button variant="danger" isLoading={deleteMutation.isPending} onClick={handleConfirm}>
            <Trash2 className="h-4 w-4" />
            Delete Event
          </Button>
        </div>
      </div>
    </Modal>
  );
}
