import { Search, SlidersHorizontal, X } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/Input';
import { Select } from '@/components/ui/Select';
import { getSearchFilterValidationError } from '@/features/events/hooks/useEventsQuery';
import { formatCategoryLabel } from '@/lib/formatters';
import { EVENT_CATEGORIES, type EventCategory, type EventSearchFilters } from '@/features/events/types/event';

interface EventFilterBarProps {
  filters: EventSearchFilters;
  onChange: (next: EventSearchFilters) => void;
  onReset: () => void;
}

export function EventFilterBar({ filters, onChange, onReset }: EventFilterBarProps) {
  const hasFilters = Boolean(
    filters.name ||
      filters.venue ||
      filters.category ||
      filters.dateFrom ||
      filters.dateTo ||
      filters.minPrice ||
      filters.maxPrice,
  );
  const validationError = getSearchFilterValidationError(filters);

  return (
    <section
      aria-label="Search and filter upcoming events"
      className="rounded-2xl border border-slate-200 bg-white p-4 shadow-xs sm:p-5"
    >
      <div className="mb-4 flex items-center justify-between gap-3">
        <div className="flex items-center gap-2 text-sm font-semibold text-slate-800">
          <SlidersHorizontal className="h-4 w-4 text-indigo-600" />
          <span>Search &amp; Filter Events</span>
        </div>
        {hasFilters && (
          <Button variant="ghost" size="sm" onClick={onReset}>
            <X className="h-3.5 w-3.5" />
            Clear Filters
          </Button>
        )}
      </div>

      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <div className="relative">
          <Input
            label="Event Name"
            placeholder="Search concerts, summits..."
            value={filters.name ?? ''}
            onChange={(e) => onChange({ ...filters, name: e.target.value })}
            className="pl-9"
          />
          <Search className="pointer-events-none absolute top-9 left-3 h-4 w-4 text-slate-400" />
        </div>

        <Input
          label="Venue"
          placeholder="City, hall, or stadium"
          value={filters.venue ?? ''}
          onChange={(e) => onChange({ ...filters, venue: e.target.value })}
        />

        <Select
          label="Category"
          value={filters.category ?? ''}
          onChange={(e) =>
            onChange({
              ...filters,
              category: (e.target.value as EventCategory | '') || '',
            })
          }
        >
          <option value="">All Categories</option>
          {EVENT_CATEGORIES.map((category) => (
            <option key={category} value={category}>
              {formatCategoryLabel(category)}
            </option>
          ))}
        </Select>

        <div className="grid grid-cols-2 gap-2">
          <Input
            label="Min Price ($)"
            type="number"
            min="0"
            step="1"
            placeholder="0"
            value={filters.minPrice ?? ''}
            onChange={(e) => onChange({ ...filters, minPrice: e.target.value })}
          />
          <Input
            label="Max Price ($)"
            type="number"
            min="0"
            step="1"
            placeholder="500"
            value={filters.maxPrice ?? ''}
            onChange={(e) => onChange({ ...filters, maxPrice: e.target.value })}
          />
        </div>

        <Input
          label="From Date"
          type="date"
          value={filters.dateFrom ?? ''}
          onChange={(e) => onChange({ ...filters, dateFrom: e.target.value })}
        />

        <Input
          label="To Date"
          type="date"
          value={filters.dateTo ?? ''}
          onChange={(e) => onChange({ ...filters, dateTo: e.target.value })}
        />
      </div>

      {validationError && (
        <p role="alert" className="mt-3 text-xs font-medium text-red-600">
          {validationError}
        </p>
      )}
    </section>
  );
}
