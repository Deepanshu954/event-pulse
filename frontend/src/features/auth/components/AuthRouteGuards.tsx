import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { useAuthStore } from '@/features/auth/store/useAuthStore';
import { EmptyState } from '@/components/feedback/FeedbackStates';
import { ShieldAlert } from 'lucide-react';
import { Link } from 'react-router-dom';
import { Button } from '@/components/ui/Button';

export function GuestRoute() {
  const user = useAuthStore((state) => state.user);
  const location = useLocation();

  if (user) {
    const from = (location.state as { from?: unknown } | null)?.from;
    const target = typeof from === 'string' && from.startsWith('/') ? from : '/events';
    return <Navigate to={target} replace />;
  }

  return <Outlet />;
}

export function ProtectedRoute() {
  const user = useAuthStore((state) => state.user);
  const signedOutExplicitly = useAuthStore((state) => state.signedOutExplicitly);
  const location = useLocation();

  if (!user) {
    return (
      <Navigate
        to="/login"
        replace
        state={signedOutExplicitly ? null : { from: location.pathname + location.search }}
      />
    );
  }

  return <Outlet />;
}

export function AdminRoute() {
  const user = useAuthStore((state) => state.user);

  if (!user) {
    return <Navigate to="/login" replace />;
  }

  if (user.role !== 'ADMIN') {
    return (
      <div className="mx-auto max-w-xl py-12">
        <EmptyState
          icon={<ShieldAlert className="h-6 w-6 text-red-600" />}
          title="Administrator Access Required"
          description="Only EventPulse administrators can manage events and seat allocations."
          action={
            <Link to="/events">
              <Button>Back to Upcoming Events</Button>
            </Link>
          }
        />
      </div>
    );
  }

  return <Outlet />;
}
