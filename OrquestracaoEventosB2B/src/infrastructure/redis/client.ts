import Redis from 'ioredis';
import { appConfig } from '../../config/index.js';
import { logger } from '../logging/logger.js';

let redisClient: Redis | null = null;

export function getRedis(): Redis {
  if (!redisClient) {
    redisClient = new Redis(appConfig.redisUrl, {
      maxRetriesPerRequest: null,
      enableReadyCheck: true,
      lazyConnect: false,
    });

    redisClient.on('error', (err) => {
      logger.error({ err }, 'Erro na conexão Redis');
    });

    redisClient.on('connect', () => {
      logger.info('Conectado ao Redis');
    });
  }
  return redisClient;
}

export async function closeRedis(): Promise<void> {
  if (redisClient) {
    await redisClient.quit();
    redisClient = null;
  }
}

export type IdempotencyReserveResult =
  | { status: 'reserved' }
  | { status: 'conflict'; eventId: string };

export class IdempotencyStore {
  private readonly prefix = 'idempotency:';

  constructor(private readonly ttlSeconds: number) {}

  async get(key: string): Promise<string | null> {
    return getRedis().get(`${this.prefix}${key}`);
  }

  /**
   * Reserva atomicamente a chave com SET NX antes de criar o evento.
   * Retorna conflict se a chave já existir (evento já processado ou em andamento).
   */
  async reserve(key: string, eventId: string): Promise<IdempotencyReserveResult> {
    const result = await getRedis().set(
      `${this.prefix}${key}`,
      eventId,
      'EX',
      this.ttlSeconds,
      'NX'
    );

    if (result === 'OK') {
      return { status: 'reserved' };
    }

    const existingId = await this.get(key);
    if (existingId) {
      return { status: 'conflict', eventId: existingId };
    }

    return { status: 'conflict', eventId };
  }

  async release(key: string): Promise<void> {
    await getRedis().del(`${this.prefix}${key}`);
  }

  async delete(key: string): Promise<void> {
    await this.release(key);
  }
}
