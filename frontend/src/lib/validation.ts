const WHOLE_NUMBER_PATTERN = /^\d+$/;

export interface WholeIntegerValidationOptions {
  emptyMessage: string;
  invalidMessage: string;
  minValue?: number;
  minMessage?: string;
  maxValue: number;
  maxMessage: string;
}

export interface WholeIntegerValidationResult {
  parsedValue: number | null;
  validationError: string | null;
}

/**
 * Validates raw user-entered numeric text without truncating decimals via parseInt
 * or coercing empty input to zero.
 */
export function validatePositiveWholeInteger(
  rawValue: string,
  {
    emptyMessage,
    invalidMessage,
    minValue = 1,
    minMessage = invalidMessage,
    maxValue,
    maxMessage,
  }: WholeIntegerValidationOptions,
): WholeIntegerValidationResult {
  const trimmed = rawValue.trim();
  if (!trimmed) {
    return { parsedValue: null, validationError: emptyMessage };
  }
  if (!WHOLE_NUMBER_PATTERN.test(trimmed)) {
    return { parsedValue: null, validationError: invalidMessage };
  }
  const parsed = Number(trimmed);
  if (parsed > maxValue) {
    return { parsedValue: null, validationError: maxMessage };
  }
  if (!Number.isSafeInteger(parsed) || parsed < minValue) {
    return { parsedValue: null, validationError: minMessage };
  }
  return { parsedValue: parsed, validationError: null };
}
