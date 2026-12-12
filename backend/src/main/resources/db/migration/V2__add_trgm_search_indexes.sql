-- Forward-only V2 migration: Trigram GIN indexes to accelerate case-insensitive substring searches on event name and venue.
CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE INDEX IF NOT EXISTS idx_events_name_trgm
    ON events USING gin (LOWER(name) gin_trgm_ops)
    WHERE deleted_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_events_venue_trgm
    ON events USING gin (LOWER(venue) gin_trgm_ops)
    WHERE deleted_at IS NULL;
