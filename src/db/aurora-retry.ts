function errorText(error: unknown): string {
  if (error instanceof Error) {
    return `${error.message} ${error.cause instanceof Error ? error.cause.message : ''}`;
  }
  return String(error);
}

export function isAuroraResumingError(error: unknown): boolean {
  const text = errorText(error);
  return (
    text.includes('DatabaseResumingException') ||
    text.includes('resuming after being auto-paused')
  );
}

/** RDS Data API throws while Aurora Serverless v2 resumes from auto-pause. */
export async function withAuroraResumeRetry<T>(
  fn: () => Promise<T>,
  options?: { attempts?: number; baseDelayMs?: number },
): Promise<T> {
  const attempts = options?.attempts ?? 8;
  const baseDelayMs = options?.baseDelayMs ?? 1200;
  let last: unknown;

  for (let i = 0; i < attempts; i++) {
    try {
      return await fn();
    } catch (error) {
      last = error;
      if (!isAuroraResumingError(error) || i === attempts - 1) {
        throw error;
      }
      await new Promise((resolve) =>
        setTimeout(resolve, baseDelayMs * (i + 1)),
      );
    }
  }

  throw last;
}