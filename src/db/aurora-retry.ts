/** Errors from RDS Data API while Aurora Serverless v2 is auto-paused or resuming. */
export function isAuroraResumingError(error: unknown): boolean {
  if (!error || typeof error !== 'object') {
    return false;
  }

  const err = error as {
    name?: string;
    message?: string;
    Code?: string;
    __type?: string;
  };

  const name = err.name ?? err.Code ?? err.__type ?? '';
  if (
    name === 'DatabaseResumingException' ||
    name === 'BadRequestException' && err.message?.includes('resuming')
  ) {
    return true;
  }

  const text =
    typeof err.message === 'string'
      ? err.message
      : error instanceof Error
        ? error.message
        : String(error);

  const lower = text.toLowerCase();
  return (
    lower.includes('databaseresumingexception') ||
    lower.includes('resuming after being auto-paused') ||
    lower.includes('database is resuming') ||
    lower.includes('dbinstancenotready') ||
    lower.includes('aurora db instance is resuming') ||
    lower.includes('database is starting up')
  );
}

export type AuroraResumeRetryOptions = {
  /** Total attempts including the first (default 8). */
  attempts?: number;
  /** First backoff step in ms (default 1200). */
  baseDelayMs?: number;
  /** Cap per wait (default 3500) so Lambda stays within timeout. */
  maxDelayMs?: number;
};

/**
 * Retry when Aurora is waking from 0 ACU / auto-pause. Used around RDS Data API calls.
 */
export async function withAuroraResumeRetry<T>(
  fn: () => Promise<T>,
  options?: AuroraResumeRetryOptions,
): Promise<T> {
  const attempts = options?.attempts ?? 8;
  const baseDelayMs = options?.baseDelayMs ?? 1200;
  const maxDelayMs = options?.maxDelayMs ?? 3500;
  let last: unknown;

  for (let i = 0; i < attempts; i++) {
    try {
      return await fn();
    } catch (error) {
      last = error;
      if (!isAuroraResumingError(error) || i === attempts - 1) {
        throw error;
      }
      const delay = Math.min(baseDelayMs * (i + 1), maxDelayMs);
      await new Promise((resolve) => setTimeout(resolve, delay));
    }
  }

  throw last;
}