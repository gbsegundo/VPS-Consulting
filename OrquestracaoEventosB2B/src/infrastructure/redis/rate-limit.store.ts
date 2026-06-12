import type { FastifyRequest } from 'fastify';
import { getRedis } from './client.js';

interface RateLimitStoreCtorOptions {
  timeWindow?: number;
  prefix?: string;
}

interface RateLimitResult {
  current: number;
  ttl: number;
}

/**
 * Store Redis para @fastify/rate-limit — compartilhado entre instâncias da API.
 * Passar a classe (não instância) em `store: RedisRateLimitStore`.
 */
export class RedisRateLimitStore {
  private readonly redis;
  private readonly timeWindow: number;
  private readonly prefix: string;

  constructor(options: RateLimitStoreCtorOptions = {}) {
    this.redis = getRedis();
    this.timeWindow = options.timeWindow ?? 60_000;
    this.prefix = options.prefix ?? 'rate-limit:';
  }

  incr(key: string, callback: (err: Error | null, result?: RateLimitResult) => void): void {
    const redisKey = `${this.prefix}${key}`;

    this.redis
      .multi()
      .incr(redisKey)
      .pttl(redisKey)
      .exec()
      .then((results) => {
        if (!results) {
          callback(new Error('Redis multi exec returned null'));
          return;
        }

        const incrError = results[0][0];
        if (incrError) {
          callback(incrError as Error);
          return;
        }

        const current = results[0][1] as number;
        let ttlMs = results[1][1] as number;

        if (current === 1 || ttlMs < 0) {
          return this.redis.pexpire(redisKey, this.timeWindow).then(() => {
            callback(null, {
              current,
              ttl: Date.now() + this.timeWindow,
            });
          });
        }

        callback(null, {
          current,
          ttl: Date.now() + ttlMs,
        });
        return undefined;
      })
      .catch((err: Error) => callback(err));
  }

  child(_routeOptions: unknown): RedisRateLimitStore {
    return new RedisRateLimitStore({
      timeWindow: this.timeWindow,
      prefix: this.prefix,
    });
  }
}

export function buildRateLimitKey(request: FastifyRequest): string {
  const partnerHeader = request.headers['x-partner-id'];
  if (partnerHeader) {
    return `partner:${String(partnerHeader)}`;
  }

  const partnerId = (request.body as { partnerId?: string } | undefined)?.partnerId;
  if (partnerId) {
    return `partner:${partnerId}`;
  }

  return `ip:${request.ip}`;
}
