import { config } from 'dotenv';

config();

function requireEnv(key: string, defaultValue?: string): string {
  const value = process.env[key] ?? defaultValue;
  if (value === undefined) {
    throw new Error(`Missing required environment variable: ${key}`);
  }
  return value;
}

export const appConfig = {
  nodeEnv: process.env.NODE_ENV ?? 'development',
  port: parseInt(process.env.PORT ?? '3000', 10),
  host: process.env.HOST ?? '0.0.0.0',
  databaseUrl: requireEnv('DATABASE_URL', 'postgresql://postgres:123456@localhost:5432/eventos_b2b'),
  redisUrl: requireEnv('REDIS_URL', 'redis://localhost:6379'),
  rateLimit: {
    max: parseInt(process.env.RATE_LIMIT_MAX ?? '100', 10),
    windowMs: parseInt(process.env.RATE_LIMIT_WINDOW_MS ?? '60000', 10),
  },
  retry: {
    maxAttempts: parseInt(process.env.MAX_RETRY_ATTEMPTS ?? '3', 10),
    backoffMs: parseInt(process.env.RETRY_BACKOFF_MS ?? '5000', 10),
  },
  idempotencyTtlSeconds: parseInt(process.env.IDEMPOTENCY_TTL_SECONDS ?? '86400', 10),
  workerConcurrency: parseInt(process.env.WORKER_CONCURRENCY ?? '10', 10),
  downstreamFailureRate: parseFloat(process.env.DOWNSTREAM_FAILURE_RATE ?? '0.1'),
  isProduction: (process.env.NODE_ENV ?? 'development') === 'production',
};
