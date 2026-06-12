import { FastifyInstance, FastifyRequest, FastifyReply } from 'fastify';
import { AppError, IdempotencyConflictError } from '../../domain/errors/index.js';
import { createEventSchema, eventQuerySchema } from '../../domain/schemas/event.schema.js';
import { eventService } from '../../application/services/event.service.js';
import { logger } from '../../infrastructure/logging/logger.js';
import { eventStatusEnum, eventTypeEnum, payloadRulesByType } from '../swagger/schemas.js';

export async function errorHandler(
  error: Error,
  request: FastifyRequest,
  reply: FastifyReply
): Promise<void> {
  if (error instanceof IdempotencyConflictError) {
    const event = await eventService.getEventStatus(error.existingEventId).catch(() => null);
    reply.status(409).send({
      error: {
        code: error.code,
        message: error.message,
        existingEvent: event
          ? { id: event.id, status: event.status, externalId: event.externalId }
          : { id: error.existingEventId },
      },
    });
    return;
  }

  if (error instanceof AppError) {
    reply.status(error.statusCode).send({
      error: { code: error.code, message: error.message, details: error.details },
    });
    return;
  }

  if ((error as unknown as { validation?: unknown }).validation) {
    reply.status(400).send({
      error: {
        code: 'SCHEMA_VALIDATION_ERROR',
        message: error.message,
        details: (error as unknown as { validation: unknown }).validation,
      },
    });
    return;
  }

  logger.error({ err: error, url: request.url, method: request.method }, 'Erro não tratado');
  reply.status(500).send({
    error: { code: 'INTERNAL_ERROR', message: 'Erro interno do servidor' },
  });
}

export function registerEventRoutes(app: FastifyInstance): void {
  app.post('/api/v1/events', {
    schema: {
      tags: ['Events'],
      summary: 'Receber evento de parceiro',
      description: `
Recebe um evento B2B, valida o formato, persiste e enfileira para processamento assíncrono.

**Idempotência:** envie o header \`Idempotency-Key\` para evitar duplicatas.

**Regras de payload por tipo:**
${Object.entries(payloadRulesByType).map(([k, v]) => `- \`${k}\`: ${v}`).join('\n')}
      `.trim(),
      body: { $ref: 'CreateEventRequest#' },
      response: {
        202: { $ref: 'EventAcceptedResponse#', description: 'Evento aceito e enfileirado' },
        400: { $ref: 'ErrorResponse#', description: 'Requisição inválida' },
        409: { $ref: 'IdempotencyConflictResponse#', description: 'Evento duplicado' },
        429: { $ref: 'ErrorResponse#', description: 'Rate limit excedido' },
        500: { $ref: 'ErrorResponse#', description: 'Erro interno' },
      },
    },
  }, async (request, reply) => {
    const dto = createEventSchema.parse(request.body);
    const idempotencyKey = request.headers['idempotency-key'] as string | undefined;
    const event = await eventService.receiveEvent(dto, idempotencyKey);

    reply.status(202).send({
      id: event.id,
      externalId: event.externalId,
      type: event.type,
      status: event.status,
      message: 'Evento recebido e enfileirado para processamento',
    });
  });

  app.get('/api/v1/events/dead-letter', {
    schema: {
      tags: ['Dead Letter'],
      summary: 'Listar eventos na dead-letter queue',
      description:
        'Retorna eventos que esgotaram todas as tentativas de retry e foram movidos para a fila de dead-letter.',
      querystring: {
        type: 'object',
        properties: {
          page: { type: 'integer', minimum: 1, default: 1 },
          limit: { type: 'integer', minimum: 1, maximum: 100, default: 20 },
        },
      },
      response: {
        200: { $ref: 'EventListResponse#', description: 'Lista paginada de eventos na dead-letter' },
        429: { $ref: 'ErrorResponse#', description: 'Rate limit excedido' },
        500: { $ref: 'ErrorResponse#', description: 'Erro interno' },
      },
    },
  }, async (request) => {
    const { page = 1, limit = 20 } = request.query as { page?: number; limit?: number };
    const result = await eventService.listDeadLetterEvents(page, limit);
    return {
      data: result.events,
      pagination: {
        total: result.total,
        page,
        limit,
        totalPages: Math.ceil(result.total / limit),
      },
    };
  });

  app.get('/api/v1/events/:id', {
    schema: {
      tags: ['Events'],
      summary: 'Consultar status de processamento',
      description: 'Retorna o evento com histórico completo de cada etapa do pipeline de processamento.',
      params: {
        type: 'object',
        properties: {
          id: { type: 'string', format: 'uuid', description: 'UUID interno do evento' },
        },
        required: ['id'],
      },
      response: {
        200: { $ref: 'EventWithHistory#', description: 'Evento com histórico de processamento' },
        404: { $ref: 'ErrorResponse#', description: 'Evento não encontrado' },
        429: { $ref: 'ErrorResponse#', description: 'Rate limit excedido' },
        500: { $ref: 'ErrorResponse#', description: 'Erro interno' },
      },
    },
  }, async (request) => {
    const { id } = request.params as { id: string };
    return eventService.getEventStatus(id);
  });

  app.get('/api/v1/events', {
    schema: {
      tags: ['Events'],
      summary: 'Listar eventos',
      description: 'Lista eventos com filtros opcionais e paginação.',
      querystring: {
        type: 'object',
        properties: {
          status: {
            type: 'string',
            enum: [...eventStatusEnum],
            description: 'Filtrar por status de processamento',
          },
          type: {
            type: 'string',
            enum: [...eventTypeEnum],
            description: 'Filtrar por tipo de evento',
          },
          partnerId: { type: 'string', description: 'Filtrar por parceiro' },
          page: { type: 'integer', minimum: 1, default: 1 },
          limit: { type: 'integer', minimum: 1, maximum: 100, default: 20 },
        },
      },
      response: {
        200: { $ref: 'EventListResponse#', description: 'Lista paginada de eventos' },
        429: { $ref: 'ErrorResponse#', description: 'Rate limit excedido' },
        500: { $ref: 'ErrorResponse#', description: 'Erro interno' },
      },
    },
  }, async (request) => {
    const filters = eventQuerySchema.parse(request.query);
    const result = await eventService.listEvents(filters);
    return {
      data: result.events,
      pagination: {
        total: result.total,
        page: filters.page,
        limit: filters.limit,
        totalPages: Math.ceil(result.total / filters.limit),
      },
    };
  });

  app.post('/api/v1/events/:id/reprocess', {
    schema: {
      tags: ['Events'],
      summary: 'Reprocessar evento com falha',
      description:
        'Reprocessa manualmente um evento com status `FAILED` ou `DEAD_LETTER`. Reseta retry count e reenfileira.',
      params: {
        type: 'object',
        properties: {
          id: { type: 'string', format: 'uuid' },
        },
        required: ['id'],
      },
      response: {
        202: { $ref: 'ReprocessResponse#', description: 'Evento enfileirado para reprocessamento' },
        404: { $ref: 'ErrorResponse#', description: 'Evento não encontrado' },
        409: { $ref: 'ErrorResponse#', description: 'Estado inválido para reprocessamento' },
        429: { $ref: 'ErrorResponse#', description: 'Rate limit excedido' },
        500: { $ref: 'ErrorResponse#', description: 'Erro interno' },
      },
    },
  }, async (request, reply) => {
    const { id } = request.params as { id: string };
    const event = await eventService.reprocessEvent(id);
    reply.status(202).send({
      id: event.id,
      status: event.status,
      message: 'Evento enfileirado para reprocessamento',
    });
  });

  app.get('/api/v1/statistics', {
    schema: {
      tags: ['Statistics'],
      summary: 'Estatísticas de processamento',
      description:
        'Retorna métricas agregadas: totais por status, tipo, parceiro, dead-letter e estado das filas.',
      response: {
        200: { $ref: 'StatisticsResponse#', description: 'Estatísticas agregadas' },
        429: { $ref: 'ErrorResponse#', description: 'Rate limit excedido' },
        500: { $ref: 'ErrorResponse#', description: 'Erro interno' },
      },
    },
  }, async () => {
    const { getQueueStats } = await import('../../infrastructure/queue/event.queue.js');
    const stats = await eventService.getStatistics();
    const queueStats = await getQueueStats();
    return { ...stats, queues: queueStats };
  });
}
