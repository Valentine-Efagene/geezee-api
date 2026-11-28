import { RDSDataClient } from '@aws-sdk/client-rds-data';
import { withAuroraResumeRetry } from './aurora-retry.js';

/** Wrap Data API `send` so every Drizzle query retries while Aurora resumes. */
export function createResilientRdsDataClient(): RDSDataClient {
  const inner = new RDSDataClient({});

  return new Proxy(inner, {
    get(target, prop, receiver) {
      if (prop === 'send') {
        return (...args: unknown[]) =>
          withAuroraResumeRetry(() =>
            Reflect.apply(
              target.send as (...a: unknown[]) => Promise<unknown>,
              target,
              args,
            ),
          );
      }
      return Reflect.get(target, prop, receiver);
    },
  }) as RDSDataClient;
}