import { describe, it, expect, beforeAll, afterAll } from 'vitest';
import { buildApp } from '../src/app.js';
import { FastifyInstance } from 'fastify';

describe('API Integration', () => {
  let app: FastifyInstance;

  beforeAll(async () => {
    app = await buildApp();
    await app.ready();
  });

  afterAll(async () => {
    await app.close();
  });

  it('GET /health deve retornar status', async () => {
    const response = await app.inject({ method: 'GET', url: '/health' });
    expect(response.statusCode).toBe(200);
    const body = JSON.parse(response.body);
    expect(body).toHaveProperty('status');
    expect(body).toHaveProperty('checks');
  });

  it('GET /docs deve estar acessível', async () => {
    const response = await app.inject({ method: 'GET', url: '/docs' });
    expect(response.statusCode).toBe(200);
  });

  it('GET /metrics deve retornar métricas Prometheus', async () => {
    const response = await app.inject({ method: 'GET', url: '/metrics' });
    expect(response.statusCode).toBe(200);
    expect(response.headers['content-type']).toContain('text');
  });

  it('POST /api/v1/events deve rejeitar payload inválido', async () => {
    const response = await app.inject({
      method: 'POST',
      url: '/api/v1/events',
      payload: { externalId: '', type: 'INVALID', payload: {}, partnerId: '' },
    });
    expect(response.statusCode).toBeGreaterThanOrEqual(400);
  });

  it('GET /api/v1/events/:id deve retornar 404 para evento inexistente', async () => {
    const health = await app.inject({ method: 'GET', url: '/health' });
    const healthBody = JSON.parse(health.body) as { checks?: { database?: string } };

    if (healthBody.checks?.database !== 'healthy') {
      return;
    }

    const response = await app.inject({
      method: 'GET',
      url: '/api/v1/events/550e8400-e29b-41d4-a716-446655440099',
    });
    expect(response.statusCode).toBe(404);
  });
});
