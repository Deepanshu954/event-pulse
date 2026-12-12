import { useState } from 'react';
import { AlertTriangle } from 'lucide-react';
import { toast } from 'sonner';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { ErrorBanner } from '@/components/feedback/FeedbackStates';
import { useCancelBookingMutation } from '@/features/bookings/hooks/useBookings';
import { extractApiErrorMessage } from '@/lib/apiClient';
import { formatCurrency } from '@/lib/formatters';
import type { BookingItem } from '@/features/bookings/types/booking';

interface CancelBookingModalProps {
  booking: BookingItem | null;
  onClose: () => void;
}

export function CancelBookingModal({ booking, onClose }: CancelBookingModalProps) {
  if (!booking) {
    return null;
  }

  return <CancelBookingDialog key={booking.id} booking={booking} onClose={onClose} />;
}

function CancelBookingDialog({
  booking,
  onClose,
}: {
  booking: BookingItem;
  onClose: () => void;
}) {
  const [serverError, setServerError] = useState<string | null>(null);
  const cancelMutation = useCancelBookingMutation();

  const handleConfirm = async () => {
    setServerError(null);
    try {
      await cancelMutation.mutateAsync(booking.id);
      toast.success(
        `Booking ${booking.bookingReference} cancelled. ${booking.tickets} seat(s) returned.`,
      );
      onClose();
    } catch (error) {
      setServerError(extractApiErrorMessage(error, 'Unable to cancel booking.'));
    }
  };

  return (
    <Modal
      open
      onClose={onClose}
      title="Cancel Booking"
      subtitle={`Reference ${booking.bookingReference}`}
    >
      <div className="space-y-4">
        {serverError && <ErrorBanner message={serverError} />}

        <div className="flex items-start gap-3 rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-900">
          <AlertTriangle className="mt-0.5 h-5 w-5 shrink-0 text-amber-600" />
          <div>
            <p className="font-semibold">Are you sure you want to cancel this reservation?</p>
            <p className="mt-1 text-amber-800">
              Your {booking.tickets} ticket(s) for <strong>{booking.eventName}</strong> (total{' '}
              <span className="font-mono font-semibold">{formatCurrency(booking.totalPrice)}</span>)
              will be released immediately back to public seat availability.
            </p>
          </div>
        </div>

        <div className="flex justify-end gap-3 pt-1">
          <Button variant="outline" onClick={onClose}>
            Keep Booking
          </Button>
          <Button variant="danger" isLoading={cancelMutation.isPending} onClick={handleConfirm}>
            Confirm Cancellation
          </Button>
        </div>
      </div>
    </Modal>
  );
}
