import { describe, it, expect } from 'vitest';
import { buildRateLimitKey } from '../src/infrastructure/redis/rate-limit.store.js';
import type { FastifyRequest } from 'fastify';

function mockRequest(overrides: Partial<FastifyRequest> = {}): FastifyRequest {
  return {
    ip: '127.0.0.1',
    headers: {},
    body: undefined,
    ...overrides,
  } as FastifyRequest;
}

describe('buildRateLimitKey', () => {
  it('deve usar x-partner-id header quando presente', () => {
    const key = buildRateLimitKey(
      mockRequest({ headers: { 'x-partner-id': 'partner-001' } })
    );
    expect(key).toBe('partner:partner-001');
  });

  it('deve usar partnerId do body como fallback', () => {
    const key = buildRateLimitKey(
      mockRequest({ body: { partnerId: 'partner-002' } })
    );
    expect(key).toBe('partner:partner-002');
  });

  it('deve usar IP quando parceiro não identificado', () => {
    const key = buildRateLimitKey(mockRequest({ ip: '10.0.0.5' }));
    expect(key).toBe('ip:10.0.0.5');
  });

  it('deve priorizar header sobre body', () => {
    const key = buildRateLimitKey(
      mockRequest({
        headers: { 'x-partner-id': 'from-header' },
        body: { partnerId: 'from-body' },
      })
    );
    expect(key).toBe('partner:from-header');
  });
});
