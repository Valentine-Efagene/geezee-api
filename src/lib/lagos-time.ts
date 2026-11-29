/** Nigeria (Lagos) is fixed UTC+1 with no daylight saving. */
const LAGOS_OFFSET_MS = 60 * 60 * 1000;

function lagosCalendarParts(date: Date): { year: number; month: number; day: number } {
  const shifted = new Date(date.getTime() + LAGOS_OFFSET_MS);
  return {
    year: shifted.getUTCFullYear(),
    month: shifted.getUTCMonth(),
    day: shifted.getUTCDate(),
  };
}

/** Instant of 00:00:00.000 on the given calendar day in Africa/Lagos. */
export function startOfLagosDay(date = new Date()): Date {
  const { year, month, day } = lagosCalendarParts(date);
  return new Date(Date.UTC(year, month, day) - LAGOS_OFFSET_MS);
}

/** Inclusive end of the Lagos calendar day (23:59:59.999). */
export function endOfLagosDay(date = new Date()): Date {
  return new Date(startOfLagosDay(date).getTime() + 86_400_000 - 1);
}

export function startOfLagosMonth(date = new Date()): Date {
  const { year, month } = lagosCalendarParts(date);
  return new Date(Date.UTC(year, month, 1) - LAGOS_OFFSET_MS);
}