import { describe, it, expect, vi, beforeEach } from 'vitest';

const redisStore = new Map<string, string>();

const mockRedis = {
  get: vi.fn(async (key: string) => redisStore.get(key) ?? null),
  set: vi.fn(async (key: string, value: string, ...args: string[]) => {
    const hasNx = args.includes('NX');
    if (hasNx && redisStore.has(key)) {
      return null;
    }
    redisStore.set(key, value);
    return 'OK';
  }),
  del: vi.fn(async (key: string) => {
    redisStore.delete(key);
    return 1;
  }),
};

vi.mock('../src/infrastructure/redis/client.js', async (importOriginal) => {
  const original = await importOriginal<typeof import('../src/infrastructure/redis/client.js')>();
  return {
    ...original,
    getRedis: () => mockRedis,
  };
});

import { IdempotencyStore } from '../src/infrastructure/redis/client.js';

describe('IdempotencyStore — SET NX antes da criação', () => {
  const store = new IdempotencyStore(3600);

  beforeEach(() => {
    redisStore.clear();
    vi.clearAllMocks();
  });

  it('deve reservar chave na primeira requisição', async () => {
    const result = await store.reserve('key-001', 'event-uuid-1');
    expect(result).toEqual({ status: 'reserved' });
  });

  it('deve retornar conflict na segunda requisição com mesma chave', async () => {
    await store.reserve('key-001', 'event-uuid-1');
    const result = await store.reserve('key-001', 'event-uuid-2');
    expect(result).toEqual({ status: 'conflict', eventId: 'event-uuid-1' });
  });

  it('deve liberar chave após release para permitir nova reserva', async () => {
    await store.reserve('key-001', 'event-uuid-1');
    await store.release('key-001');
    const result = await store.reserve('key-001', 'event-uuid-2');
    expect(result).toEqual({ status: 'reserved' });
  });
});
