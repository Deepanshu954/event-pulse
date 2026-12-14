import { useState } from 'react';
import { Edit3, Plus, PlusCircle, Trash2 } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { Card } from '@/components/ui/Card';
import { Badge } from '@/components/ui/Badge';
import { PaginationControls } from '@/components/ui/PaginationControls';
import { EmptyState, ErrorBanner, PageSkeleton } from '@/components/feedback/FeedbackStates';
import {
  useAdminEventsQuery,
  useAdminEventsSummaryQuery,
} from '@/features/admin/hooks/useAdminEvents';
import { EventFormModal } from '@/features/admin/components/EventFormModal';
import { AddSeatsModal } from '@/features/admin/components/AddSeatsModal';
import { DeleteEventModal } from '@/features/admin/components/DeleteEventModal';
import { extractApiErrorMessage } from '@/lib/apiClient';
import { formatCurrency, formatEventDate } from '@/lib/formatters';
import type { EventItem } from '@/features/events/types/event';

export default function AdminDashboardPage() {
  const [includePast, setIncludePast] = useState(true);
  const [page, setPage] = useState(0);
  const [formOpen, setFormOpen] = useState(false);
  const [editingEvent, setEditingEvent] = useState<EventItem | null>(null);
  const [seatsTarget, setSeatsTarget] = useState<EventItem | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<EventItem | null>(null);

  const { data, isLoading, isError, error, refetch } = useAdminEventsQuery(includePast, page);
  const summaryQuery = useAdminEventsSummaryQuery(includePast);
  const events = data?.content ?? [];

  const openCreateModal = () => {
    setEditingEvent(null);
    setFormOpen(true);
  };

  const openEditModal = (event: EventItem) => {
    setEditingEvent(event);
    setFormOpen(true);
  };

  const managedEventsTotal = summaryQuery.data?.totalEvents ?? data?.totalElements ?? events.length;
  const totalRemainingSeats = summaryQuery.data?.totalAvailableSeats;
  const soldOutCount = summaryQuery.data?.soldOutEvents;

  return (
    <div className="space-y-6">
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
        <div>
          <h1 className="text-2xl font-extrabold tracking-tight text-slate-900 sm:text-3xl">
            Admin Event Console
          </h1>
          <p className="mt-1 text-sm text-slate-500">
            Create events, adjust pricing, expand seat inventory, or archive cancelled events.
          </p>
        </div>

        <div className="flex items-center gap-3">
          <label className="inline-flex cursor-pointer items-center gap-2 rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs font-medium text-slate-700">
            <input
              type="checkbox"
              checked={includePast}
              onChange={(e) => {
                setIncludePast(e.target.checked);
                setPage(0);
              }}
              className="h-4 w-4 rounded border-slate-300 text-indigo-600 focus:ring-indigo-600"
            />
            Show Past Events
          </label>

          <Button onClick={openCreateModal}>
            <Plus className="h-4 w-4" />
            Create Event
          </Button>
        </div>
      </div>

      {!isLoading && !isError && (
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
          <Card className="p-4">
            <p className="text-xs font-semibold uppercase tracking-wider text-slate-500">
              Managed Events
            </p>
            <p className="mt-1 text-2xl font-extrabold text-slate-900">{managedEventsTotal}</p>
          </Card>
          <Card className="p-4">
            <p className="text-xs font-semibold uppercase tracking-wider text-slate-500">
              Total Available Seats
            </p>
            <p className="mt-1 text-2xl font-extrabold text-indigo-600">
              {totalRemainingSeats !== undefined ? totalRemainingSeats : '—'}
            </p>
          </Card>
          <Card className="p-4">
            <p className="text-xs font-semibold uppercase tracking-wider text-slate-500">
              Sold Out Events
            </p>
            <p className="mt-1 text-2xl font-extrabold text-amber-600">
              {soldOutCount !== undefined ? soldOutCount : '—'}
            </p>
          </Card>
        </div>
      )}

      {isLoading ? (
        <PageSkeleton />
      ) : isError ? (
        <ErrorBanner
          message={extractApiErrorMessage(error, 'Failed to load admin event catalog.')}
          onRetry={() => void refetch()}
        />
      ) : events.length === 0 ? (
        <EmptyState
          icon={<Plus className="h-6 w-6" />}
          title="No events created yet"
          description="Create your first upcoming event so attendees can discover and reserve seats."
          action={<Button onClick={openCreateModal}>Create First Event</Button>}
        />
      ) : (
        <Card className="overflow-hidden">
          <div className="overflow-x-auto">
            <table className="min-w-full divide-y divide-slate-200 text-left text-sm">
              <thead className="bg-slate-50 text-xs font-semibold uppercase tracking-wider text-slate-500">
                <tr>
                  <th className="px-4 py-3.5">Event</th>
                  <th className="px-4 py-3.5">Schedule &amp; Venue</th>
                  <th className="px-4 py-3.5">Price</th>
                  <th className="px-4 py-3.5">Seats</th>
                  <th className="px-4 py-3.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 bg-white">
                {events.map((event) => (
                  <tr key={event.id} className="hover:bg-slate-50/70">
                    <td className="px-4 py-4">
                      <div className="flex items-center gap-2">
                        <span className="font-mono text-xs font-semibold text-indigo-700">
                          {event.eventCode}
                        </span>
                        <Badge tone="slate">{event.category}</Badge>
                      </div>
                      <p className="mt-1 font-semibold text-slate-900">{event.name}</p>
                    </td>
                    <td className="px-4 py-4 text-slate-600">
                      <p>{formatEventDate(event.eventDateTime)}</p>
                      <p className="text-xs text-slate-500">{event.venue}</p>
                    </td>
                    <td className="px-4 py-4 font-mono font-semibold text-slate-900">
                      {formatCurrency(event.ticketPrice)}
                    </td>
                    <td className="px-4 py-4">
                      <div className="flex items-center gap-2">
                        <span className="font-mono font-semibold text-slate-900">
                          {event.seatsAvailable}/{event.totalSeats}
                        </span>
                        {event.soldOut && <Badge tone="red">Sold Out</Badge>}
                        {event.started && <Badge tone="amber">Started</Badge>}
                      </div>
                    </td>
                    <td className="px-4 py-4">
                      <div className="flex justify-end gap-2">
                        <Button
                          variant="outline"
                          size="sm"
                          onClick={() => setSeatsTarget(event)}
                          aria-label={`Add seats for ${event.name}`}
                        >
                          <PlusCircle className="h-3.5 w-3.5" />
                          Add Seats
                        </Button>
                        <Button
                          variant="outline"
                          size="sm"
                          onClick={() => openEditModal(event)}
                          aria-label={`Edit ${event.name}`}
                        >
                          <Edit3 className="h-3.5 w-3.5" />
                          Edit
                        </Button>
                        <Button
                          variant="ghost"
                          size="sm"
                          className="text-red-600 hover:bg-red-50 hover:text-red-700"
                          onClick={() => setDeleteTarget(event)}
                          aria-label={`Delete ${event.name}`}
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </Button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {data && (
            <div className="border-t border-slate-200 px-4 pb-4">
              <PaginationControls
                page={data.page}
                totalPages={data.totalPages}
                first={data.first}
                last={data.last}
                onPageChange={setPage}
                ariaLabel="Admin events pagination"
              />
            </div>
          )}
        </Card>
      )}

      <EventFormModal
        open={formOpen}
        editingEvent={editingEvent}
        onClose={() => {
          setFormOpen(false);
          setEditingEvent(null);
        }}
      />

      <AddSeatsModal event={seatsTarget} onClose={() => setSeatsTarget(null)} />

      <DeleteEventModal event={deleteTarget} onClose={() => setDeleteTarget(null)} />
    </div>
  );
}
