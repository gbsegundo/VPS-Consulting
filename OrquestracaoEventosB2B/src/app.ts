import Fastify, { FastifyInstance } from 'fastify';
import rateLimit from '@fastify/rate-limit';
import swagger from '@fastify/swagger';
import swaggerUi from '@fastify/swagger-ui';
import { appConfig } from './config/index.js';
import { logger } from './infrastructure/logging/logger.js';
import {
  getMetrics,
  getMetricsContentType,
  httpRequestDuration,
  httpRequestsTotal,
} from './infrastructure/metrics/prometheus.js';
import { errorHandler, registerEventRoutes } from './presentation/routes/event.routes.js';
import { registerSwaggerSchemas } from './presentation/swagger/schemas.js';
import { getPool } from './infrastructure/database/client.js';
import { getRedis } from './infrastructure/redis/client.js';
import { RedisRateLimitStore, buildRateLimitKey } from './infrastructure/redis/rate-limit.store.js';

export async function buildApp(): Promise<FastifyInstance> {
  const app = Fastify({
    logger: false,
    trustProxy: true,
    requestIdHeader: 'x-request-id',
    genReqId: () => crypto.randomUUID(),
  });

  registerSwaggerSchemas(app);

  await app.register(swagger, {
    openapi: {
      openapi: '3.1.0',
      info: {
        title: 'Orquestração de Eventos B2B',
        description: `
API REST para recebimento, processamento e distribuição de eventos B2B entre parceiros comerciais.

## Fluxo
1. Parceiro envia evento via \`POST /api/v1/events\`
2. API valida, persiste e enfileira (resposta **202 Accepted**)
3. Worker processa: Validação → Enriquecimento → Distribuição
4. Consulte status via \`GET /api/v1/events/{id}\`

## Idempotência
Use o header \`Idempotency-Key\` para evitar processamento duplicado.

## Rate Limiting
100 requisições/minuto por parceiro (configurável).
        `.trim(),
        version: '1.0.0',
        contact: { name: 'Equipe de Arquitetura' },
        license: { name: 'MIT' },
      },
      servers: [
        { url: 'http://localhost:3000', description: 'Desenvolvimento local' },
        { url: 'http://api:3000', description: 'Docker Compose (rede interna)' },
      ],
      tags: [
        { name: 'Events', description: 'Recebimento, consulta e reprocessamento de eventos' },
        { name: 'Dead Letter', description: 'Eventos que esgotaram tentativas de retry' },
        { name: 'Statistics', description: 'Estatísticas agregadas e estado das filas' },
        { name: 'Health', description: 'Health checks e observabilidade' },
      ],
      components: {
        securitySchemes: {
          IdempotencyKey: {
            type: 'apiKey',
            in: 'header',
            name: 'Idempotency-Key',
            description: 'Chave de idempotência para evitar eventos duplicados',
          },
        },
      },
    },
  });

  await app.register(swaggerUi, {
    routePrefix: '/docs',
    uiConfig: {
      docExpansion: 'list',
      deepLinking: true,
      displayRequestDuration: true,
    },
    staticCSP: true,
  });

  await app.register(rateLimit, {
    max: appConfig.rateLimit.max,
    timeWindow: appConfig.rateLimit.windowMs,
    store: RedisRateLimitStore,
    keyGenerator: buildRateLimitKey,
    errorResponseBuilder: () => ({
      error: {
        code: 'RATE_LIMIT_EXCEEDED',
        message: 'Limite de requisições excedido. Tente novamente mais tarde.',
      },
    }),
  });

  app.addHook('onRequest', async (request) => {
    request.log = logger.child({
      requestId: request.id,
      method: request.method,
      url: request.url,
    });
  });

  app.addHook('onResponse', async (request, reply) => {
    const route = request.routeOptions?.url ?? request.url;
    const duration = reply.elapsedTime / 1000;

    httpRequestsTotal.inc({
      method: request.method,
      route,
      status_code: reply.statusCode.toString(),
    });
    httpRequestDuration.observe({ method: request.method, route }, duration);

    logger.info({
      requestId: request.id,
      method: request.method,
      url: request.url,
      statusCode: reply.statusCode,
      responseTime: reply.elapsedTime,
    }, 'Request completed');
  });

  app.get('/health', {
    schema: {
      tags: ['Health'],
      summary: 'Health check',
      description: 'Verifica conectividade com PostgreSQL e Redis.',
      response: {
        200: { $ref: 'HealthResponse#', description: 'Status de saúde do serviço' },
      },
    },
  }, async () => {
    const checks = { database: 'unknown', redis: 'unknown' };

    try {
      await getPool().query('SELECT 1');
      checks.database = 'healthy';
    } catch {
      checks.database = 'unhealthy';
    }

    try {
      await getRedis().ping();
      checks.redis = 'healthy';
    } catch {
      checks.redis = 'unhealthy';
    }

    const isHealthy = checks.database === 'healthy' && checks.redis === 'healthy';

    return {
      status: isHealthy ? 'healthy' : 'degraded',
      timestamp: new Date().toISOString(),
      checks,
    };
  });

  app.get('/metrics', {
    schema: { hide: true },
  }, async (_request, reply) => {
    reply.header('Content-Type', getMetricsContentType());
    return getMetrics();
  });

  registerEventRoutes(app);

  app.setErrorHandler(errorHandler);

  return app;
}
