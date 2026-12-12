import { Link } from 'react-router-dom';
import { Compass } from 'lucide-react';
import { EmptyState } from '@/components/feedback/FeedbackStates';
import { Button } from '@/components/ui/Button';

export default function NotFoundPage() {
  return (
    <div className="mx-auto max-w-xl py-16">
      <EmptyState
        icon={<Compass className="h-6 w-6" />}
        title="Page not found"
        description="The page you requested does not exist or has moved."
        action={
          <Link to="/events">
            <Button>Go to Upcoming Events</Button>
          </Link>
        }
      />
    </div>
  );
}
