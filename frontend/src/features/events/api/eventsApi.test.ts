import { describe, expect, it } from 'vitest';
import { normalizeEndDateParam, normalizeStartDateParam } from './eventsApi';

describe('eventsApi date boundary normalization', () => {
  it('normalizes YYYY-MM-DD date filters using local day bounds converted to ISO UTC', () => {
    const startIso = normalizeStartDateParam('2026-12-20');
    const endIso = normalizeEndDateParam('2026-12-20');

    expect(startIso).toBe(new Date(2026, 11, 20, 0, 0, 0, 0).toISOString());
    expect(endIso).toBe(new Date(2026, 11, 20, 23, 59, 59, 999).toISOString());
    expect(new Date(endIso!).getTime() - new Date(startIso!).getTime()).toBe(24 * 60 * 60 * 1000 - 1);
  });

  it('preserves explicit ISO timestamps with offsets and converts cleanly to UTC', () => {
    expect(normalizeStartDateParam('2026-12-21T05:30:00+05:30')).toBe('2026-12-21T00:00:00.000Z');
    expect(normalizeEndDateParam('2026-12-20T23:59:59.999Z')).toBe('2026-12-20T23:59:59.999Z');
    expect(normalizeStartDateParam(undefined)).toBeUndefined();
    expect(normalizeEndDateParam('not-a-date')).toBeUndefined();
  });
});
