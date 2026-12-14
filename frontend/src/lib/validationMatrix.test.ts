import { AxiosError, type InternalAxiosRequestConfig } from 'axios';
import { describe, expect, it } from 'vitest';
import {
  normalizeEndDateParam,
  normalizeStartDateParam,
} from '@/features/events/api/eventsApi';
import { getSearchFilterValidationError } from '@/features/events/hooks/useEventsQuery';
import type { EventSearchFilters } from '@/features/events/types/event';
import { extractApiErrorMessage } from '@/lib/apiClient';
import {
  formatCategoryLabel,
  formatCurrency,
  formatEventDate,
  toDatetimeLocalInput,
} from '@/lib/formatters';
import { validatePositiveWholeInteger } from '@/lib/validation';

function buildAxiosError(status: number, data: unknown, message = 'Request failed'): AxiosError {
  return new AxiosError(message, 'ERR_BAD_REQUEST', undefined, undefined, {
    status,
    statusText: 'Error',
    headers: {},
    config: {} as InternalAxiosRequestConfig,
    data,
  });
}

describe('Frontend Date, Filter, Currency & ProblemDetail Matrix', () => {
  const validDates = [
    '2024-02-29',
    '2025-01-01',
    '2026-01-15',
    '2026-02-28',
    '2026-03-08',
    '2026-03-31',
    '2026-04-30',
    '2026-05-15',
    '2026-06-30',
    '2026-07-04',
    '2026-08-19',
    '2026-09-30',
    '2026-10-31',
    '2026-11-01',
    '2026-11-30',
    '2026-12-01',
    '2026-12-15',
    '2026-12-31',
    '2027-01-01',
    '2027-06-15',
    '2027-12-31',
    '2028-02-29',
    '2029-07-20',
    '2030-10-10',
  ];

  const isoDateCases = [
    '2026-12-15T00:00:00.000Z',
    '2026-12-15T18:30:00+05:30',
    '2026-12-15T23:59:59-07:00',
    '2027-01-01T00:00:00Z',
    '2024-02-29T12:00:00Z',
    '2028-02-29T23:59:59Z',
  ];

  const invalidDateCases = [
    undefined,
    '',
    '   ',
    'invalid-date',
    '15-12-2026',
    '2025-02-29',
    '2026-04-31',
    '2026-99-99',
    'tomorrow',
    '2026-13-01',
    'abc-def-ghi',
    'null',
    'undefined',
    '123456',
    'NaN',
  ];

  it.each(validDates)(
    'normalizeStartDateParam(%s) resolves local midnight ISO string',
    (dateStr) => {
      const [y, m, d] = dateStr.split('-').map(Number);
      const expected = new Date(y, m - 1, d, 0, 0, 0, 0).toISOString();
      expect(normalizeStartDateParam(dateStr)).toBe(expected);
      expect(normalizeStartDateParam(`  ${dateStr}  `)).toBe(expected);
    },
  );

  it.each(isoDateCases)(
    'normalizeStartDateParam preserves valid ISO timestamp %s',
    (iso) => {
      expect(normalizeStartDateParam(iso)).toBe(new Date(iso).toISOString());
    },
  );

  it.each(invalidDateCases)(
    'normalizeStartDateParam rejects/returns undefined for %s',
    (bad) => {
      expect(normalizeStartDateParam(bad)).toBeUndefined();
    },
  );

  it.each(validDates)(
    'normalizeEndDateParam(%s) resolves local 23:59:59.999 ISO string',
    (dateStr) => {
      const [y, m, d] = dateStr.split('-').map(Number);
      const expected = new Date(y, m - 1, d, 23, 59, 59, 999).toISOString();
      expect(normalizeEndDateParam(dateStr)).toBe(expected);
      expect(normalizeEndDateParam(`  ${dateStr}  `)).toBe(expected);
    },
  );

  it.each(isoDateCases)(
    'normalizeEndDateParam preserves valid ISO timestamp %s',
    (iso) => {
      expect(normalizeEndDateParam(iso)).toBe(new Date(iso).toISOString());
    },
  );

  it.each(invalidDateCases)(
    'normalizeEndDateParam rejects/returns undefined for %s',
    (bad) => {
      expect(normalizeEndDateParam(bad)).toBeUndefined();
    },
  );

  it.each(validDates)(
    'local day range (%s) spans exact calendar day end-of-day minus midnight',
    (dateStr) => {
      const startMs = Date.parse(normalizeStartDateParam(dateStr)!);
      const endMs = Date.parse(normalizeEndDateParam(dateStr)!);
      expect(endMs).toBeGreaterThan(startMs);
      // 23h 59m 59.999s (or +/- 1h across DST transition dates)
      const diffHours = (endMs - startMs) / 3_600_000;
      expect(diffHours).toBeGreaterThan(22.9);
      expect(diffHours).toBeLessThan(25.1);
    },
  );

  const filterValidationCases: Array<[string, EventSearchFilters, string | null]> = [
    ['empty-filters', {}, null],
    ['blank-strings', { name: ' ', venue: '', category: '', dateFrom: '', dateTo: '', minPrice: '', maxPrice: '' }, null],
    ['equal-dates', { dateFrom: '2027-05-01', dateTo: '2027-05-01' }, null],
    ['ordered-dates', { dateFrom: '2027-05-01', dateTo: '2027-05-02' }, null],
    ['year-span-dates', { dateFrom: '2026-12-31', dateTo: '2027-01-01' }, null],
    ['inverted-1-day', { dateFrom: '2027-05-02', dateTo: '2027-05-01' }, 'From Date cannot be after To Date.'],
    ['inverted-1-month', { dateFrom: '2027-06-01', dateTo: '2027-05-01' }, 'From Date cannot be after To Date.'],
    ['inverted-1-year', { dateFrom: '2028-01-01', dateTo: '2027-12-31' }, 'From Date cannot be after To Date.'],
    ['zero-prices', { minPrice: '0', maxPrice: '0' }, null],
    ['equal-decimal-prices', { minPrice: '49.99', maxPrice: '49.99' }, null],
    ['ordered-decimal-prices', { minPrice: '49.99', maxPrice: '50.00' }, null],
    ['min-only-zero', { minPrice: '0' }, null],
    ['max-only-high', { maxPrice: '9999.99' }, null],
    ['min-only-decimal', { minPrice: '12.50' }, null],
    ['negative-min-int', { minPrice: '-1' }, 'Min Price must be a non-negative number.'],
    ['negative-min-cent', { minPrice: '-0.01' }, 'Min Price must be a non-negative number.'],
    ['nan-min', { minPrice: 'abc' }, 'Min Price must be a non-negative number.'],
    ['infinity-min', { minPrice: 'Infinity' }, 'Min Price must be a non-negative number.'],
    ['negative-max-int', { maxPrice: '-10' }, 'Max Price must be a non-negative number.'],
    ['negative-max-cent', { maxPrice: '-0.01' }, 'Max Price must be a non-negative number.'],
    ['nan-max', { maxPrice: 'free' }, 'Max Price must be a non-negative number.'],
    ['infinity-max', { maxPrice: 'Infinity' }, 'Max Price must be a non-negative number.'],
    ['min-exceeds-max-by-1', { minPrice: '100', maxPrice: '99' }, 'Min Price cannot exceed Max Price.'],
    ['min-exceeds-max-by-cent', { minPrice: '50.01', maxPrice: '50.00' }, 'Min Price cannot exceed Max Price.'],
    ['min-exceeds-max-above-zero', { minPrice: '0.01', maxPrice: '0' }, 'Min Price cannot exceed Max Price.'],
    ['full-valid-filters', { name: 'Jazz', venue: 'Arena', category: 'CONCERT', dateFrom: '2027-01-01', dateTo: '2027-12-31', minPrice: '10', maxPrice: '200' }, null],
  ];

  // Expand additional category + price range combinations into the validation matrix
  const categories = ['CONCERT', 'CONFERENCE', 'SPORTS', 'THEATRE', 'WORKSHOP', 'FESTIVAL', 'OTHER'] as const;
  for (const cat of categories) {
    filterValidationCases.push([`valid-cat-${cat}`, { category: cat, minPrice: '10', maxPrice: '50' }, null]);
    filterValidationCases.push([`invalid-cat-price-inv-${cat}`, { category: cat, minPrice: '80', maxPrice: '20' }, 'Min Price cannot exceed Max Price.']);
    filterValidationCases.push([`invalid-cat-date-inv-${cat}`, { category: cat, dateFrom: '2027-09-10', dateTo: '2027-09-09' }, 'From Date cannot be after To Date.']);
  }
  for (let p = 0; p < 15; p++) {
    const low = String(p * 10);
    const high = String(p * 10 + 25);
    filterValidationCases.push([`valid-bracket-${low}-${high}`, { minPrice: low, maxPrice: high }, null]);
    filterValidationCases.push([`invalid-bracket-${high}-${low}`, { minPrice: high, maxPrice: low }, 'Min Price cannot exceed Max Price.']);
  }

  it.each(filterValidationCases)(
    'getSearchFilterValidationError(%s) returns expected validation state',
    (_label, filters, expectedError) => {
      expect(getSearchFilterValidationError(filters)).toBe(expectedError);
    },
  );

  const currencyCases: Array<[number, string]> = [
    [0, '$0.00'],
    [0.01, '$0.01'],
    [1, '$1.00'],
    [19.9, '$19.90'],
    [49.99, '$49.99'],
    [100, '$100.00'],
    [1234.56, '$1,234.56'],
    [99999.99, '$99,999.99'],
    [1000000, '$1,000,000.00'],
    [0.5, '$0.50'],
  ];

  it.each(currencyCases)('formatCurrency(%s) -> %s', (amount, expected) => {
    expect(formatCurrency(amount)).toBe(expected);
  });

  const dateFormattingCases: Array<[string, boolean]> = [
    ['2026-12-15T18:30:00Z', true],
    ['2027-01-01T00:00:00Z', true],
    ['2027-06-30T12:15:00+05:30', true],
    ['2024-02-29T23:59:00Z', true],
    ['2028-02-29T08:05:00Z', true],
    ['not-an-iso-string', false],
    ['', false],
    ['2026-99-99', false],
    ['invalid', false],
    ['NaN', false],
  ];

  it.each(dateFormattingCases)(
    'formatEventDate and toDatetimeLocalInput handle %s safely (valid=%s)',
    (input, isValid) => {
      if (isValid) {
        const formatted = formatEventDate(input);
        expect(formatted).not.toBe(input);
        expect(toDatetimeLocalInput(input)).toMatch(/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/);
      } else {
        expect(formatEventDate(input)).toBe(input);
        expect(toDatetimeLocalInput(input)).toBe('');
      }
    },
  );

  const apiErrorCases: Array<[string, unknown, string | undefined, string]> = [
    ['single-field-error', buildAxiosError(400, { errors: { email: 'Invalid email' }, detail: 'ignored' }), undefined, 'email: Invalid email'],
    ['multi-field-errors', buildAxiosError(400, { errors: { email: 'Required', password: 'Too short' } }), undefined, 'email: Required • password: Too short'],
    ['detail-conflict', buildAxiosError(409, { detail: 'Only 2 seats remaining', title: 'Conflict' }), undefined, 'Only 2 seats remaining'],
    ['detail-forbidden', buildAxiosError(403, { detail: 'Origin rejected' }), undefined, 'Origin rejected'],
    ['detail-locked', buildAxiosError(423, { detail: 'Account locked for 15 minutes' }), undefined, 'Account locked for 15 minutes'],
    ['title-only-problem', buildAxiosError(500, { title: 'Internal Server Error' }), undefined, 'Internal Server Error'],
    ['empty-errors-falls-back-detail', buildAxiosError(400, { errors: {}, detail: 'Bad JSON payload' }), undefined, 'Bad JSON payload'],
    ['empty-data-uses-axios-message', buildAxiosError(502, {}, 'Bad Gateway'), undefined, 'Bad Gateway'],
    ['null-data-uses-axios-message', buildAxiosError(503, null, 'Service Unavailable'), undefined, 'Service Unavailable'],
    ['native-error-instance', new Error('Network disconnected'), undefined, 'Network disconnected'],
    ['empty-native-error-uses-fallback', new Error(''), 'Custom fallback', 'Custom fallback'],
    ['null-error-default-fallback', null, undefined, 'Something went wrong. Please try again.'],
    ['undefined-error-custom-fallback', undefined, 'Try again soon', 'Try again soon'],
    ['primitive-string-fallback', 'unexpected string', 'Safe fallback', 'Safe fallback'],
    ['primitive-number-fallback', 500, 'Safe fallback', 'Safe fallback'],
  ];

  for (const status of [400, 401, 403, 404, 409, 422, 423, 429, 500, 503]) {
    apiErrorCases.push([
      `http-status-${status}-problem`,
      buildAxiosError(status, { status, detail: `Handled HTTP ${status}` }),
      undefined,
      `Handled HTTP ${status}`,
    ]);
  }

  it.each(apiErrorCases)(
    'extractApiErrorMessage(%s) extracts safe user message',
    (_label, error, fallback, expected) => {
      expect(extractApiErrorMessage(error, fallback)).toBe(expected);
    },
  );

  it.each([
    ['CONCERT', 'Concert'],
    ['CONFERENCE', 'Conference'],
    ['SPORTS', 'Sports'],
    ['THEATRE', 'Theatre'],
    ['WORKSHOP', 'Workshop'],
    ['FESTIVAL', 'Festival'],
    ['OTHER', 'Other'],
    ['', ''],
  ])('formatCategoryLabel(%s) -> %s', (input, expected) => {
    expect(formatCategoryLabel(input)).toBe(expected);
  });

  it.each<
    [string, string, number, number | null, string | null]
  >([
    ['empty', '', 10, null, 'Empty error'],
    ['decimal', '2.5', 10, null, 'Invalid error'],
    ['zero-below-min', '0', 10, null, 'Min error'],
    ['exceeds-max', '11', 10, null, 'Max error'],
    ['unsafe-huge-integer', '9007199254740993', 10, null, 'Max error'],
    ['trimmed-valid', '  7  ', 10, 7, null],
    ['exact-max', '10', 10, 10, null],
  ])(
    'validatePositiveWholeInteger(%s) enforces strict whole-integer bounds',
    (_label, raw, maxValue, expectedValue, expectedError) => {
      const result = validatePositiveWholeInteger(raw, {
        emptyMessage: 'Empty error',
        invalidMessage: 'Invalid error',
        minValue: 1,
        minMessage: 'Min error',
        maxValue,
        maxMessage: 'Max error',
      });
      expect(result.parsedValue).toBe(expectedValue);
      expect(result.validationError).toBe(expectedError);
    },
  );
});
