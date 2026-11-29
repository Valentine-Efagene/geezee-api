import { z } from 'zod';

const duration = z
  .string()
  .regex(/^\d+(ms|s|m|h|d)$/);

const baseEnvSchema = z.object({
  NODE_ENV: z
    .enum(['development', 'test', 'production'])
    .default('development'),
  PORT: z.coerce.number().int().positive().default(3001),
  STAGE: z.enum(['dev', 'prod', 'test']).default('dev'),
  DATABASE_URL: z.string().url(),
  JWT_SECRET: z.string().min(32),
  JWT_ACCESS_TTL: duration.default('15m'),
  CORS_ORIGINS: z
    .string()
    .default('http://localhost:3000')
    .transform((value) =>
      value
        .split(',')
        .map((origin) => origin.trim())
        .filter(Boolean),
    )
    .pipe(z.array(z.url())),
  AUTH_REQUIRE_EMAIL_VERIFICATION: z
    .enum(['true', 'false'])
    .default('false')
    .transform((v) => v === 'true'),
  AUTH_LOG_EMAIL_CODES: z
    .enum(['true', 'false'])
    .optional()
    .transform((v) => v === 'true'),
  ENABLE_SWAGGER: z.enum(['true', 'false', '']).optional(),
  ADMIN_EMAILS: z.string().optional(),
  PAYSTACK_SECRET_KEY: z.string().min(1).optional(),
  PAYSTACK_API_URL: z
    .string()
    .url()
    .default('https://api.paystack.co'),
  CHECKOUT_CALLBACK_BASE_URL: z.string().url().optional(),
  STOREFRONT_URL: z.string().url().optional(),
  SENTRY_DSN: z.string().url().optional(),
});

export const envSchema = baseEnvSchema;

export type Env = z.infer<typeof baseEnvSchema>;

export function validateEnv(config: Record<string, unknown>): Env {
  if (!config.CORS_ORIGINS && config.CORS_ORIGIN) {
    config = { ...config, CORS_ORIGINS: config.CORS_ORIGIN };
  }
  const parsed = envSchema.safeParse(config);
  if (!parsed.success) {
    const detail = parsed.error.issues
      .map((i) => `${i.path.join('.')}: ${i.message}`)
      .join('; ');
    throw new Error(`Config validation error: ${detail}`);
  }
  return parsed.data;
}