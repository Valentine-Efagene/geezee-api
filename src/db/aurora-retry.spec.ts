import { describe, expect, it, vi } from 'vitest';
import {
  isAuroraResumingError,
  withAuroraResumeRetry,
} from './aurora-retry.js';

describe('aurora-retry', () => {
  it('detects DatabaseResumingException by name', () => {
    expect(
      isAuroraResumingError({ name: 'DatabaseResumingException', message: 'x' }),
    ).toBe(true);
  });

  it('detects resume message text', () => {
    expect(
      isAuroraResumingError(
        new Error('The DB is resuming after being auto-paused'),
      ),
    ).toBe(true);
  });

  it('retries transient resume errors then succeeds', async () => {
    const fn = vi
      .fn()
      .mockRejectedValueOnce({
        name: 'DatabaseResumingException',
        message: 'wait',
      })
      .mockResolvedValueOnce('ok');

    await expect(
      withAuroraResumeRetry(fn, {
        attempts: 3,
        baseDelayMs: 1,
        maxDelayMs: 2,
      }),
    ).resolves.toBe('ok');
    expect(fn).toHaveBeenCalledTimes(2);
  });

  it('does not retry unrelated errors', async () => {
    const err = new Error('syntax error');
    await expect(
      withAuroraResumeRetry(() => Promise.reject(err), {
        attempts: 3,
        baseDelayMs: 1,
      }),
    ).rejects.toBe(err);
  });
});