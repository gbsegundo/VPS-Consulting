export const eventTypeEnum = [
  'VENDA',
  'DEVOLUCAO',
  'ATUALIZACAO_ESTOQUE',
  'PEDIDO_CRIADO',
  'PEDIDO_CANCELADO',
  'PAGAMENTO_CONFIRMADO',
];

export const eventStatusEnum = [
  'RECEIVED',
  'VALIDATING',
  'ENRICHING',
  'DISTRIBUTING',
  'COMPLETED',
  'FAILED',
  'DEAD_LETTER',
  'REPROCESSING',
];

export const swaggerSchemas = [
  {
    $id: 'ErrorResponse',
    type: 'object',
    properties: {
      error: {
        type: 'object',
        properties: {
          code: { type: 'string' },
          message: { type: 'string' },
          details: { type: 'array', items: { type: 'string' } },
        },
        required: ['code', 'message'],
      },
    },
  },
  {
    $id: 'IdempotencyConflictResponse',
    type: 'object',
    properties: {
      error: {
        type: 'object',
        properties: {
          code: { type: 'string' },
          message: { type: 'string' },
          existingEvent: {
            type: 'object',
            properties: {
              id: { type: 'string', format: 'uuid' },
              status: { type: 'string' },
              externalId: { type: 'string' },
            },
          },
        },
      },
    },
  },
  {
    $id: 'CreateEventRequest',
    type: 'object',
    required: ['externalId', 'type', 'payload', 'partnerId'],
    properties: {
      externalId: {
        type: 'string',
        maxLength: 255,
        description: 'ID único do evento no sistema do parceiro',
      },
      type: {
        type: 'string',
        enum: eventTypeEnum,
        description: 'Tipo do evento B2B',
      },
      payload: {
        type: 'object',
        additionalProperties: true,
        description: 'Dados do evento em JSON. Campos obrigatórios variam por tipo.',
      },
      partnerId: {
        type: 'string',
        maxLength: 100,
        description: 'Identificador do parceiro comercial',
      },
      timestamp: {
        type: 'string',
        format: 'date-time',
        description: 'Data/hora do evento (ISO 8601). Default: momento do recebimento.',
      },
    },
  },
  {
    $id: 'EventAcceptedResponse',
    type: 'object',
    properties: {
      id: { type: 'string', format: 'uuid' },
      externalId: { type: 'string' },
      type: { type: 'string' },
      status: { type: 'string', enum: ['RECEIVED'] },
      message: { type: 'string' },
    },
  },
  {
    $id: 'ProcessingHistoryEntry',
    type: 'object',
    properties: {
      id: { type: 'string', format: 'uuid' },
      eventId: { type: 'string', format: 'uuid' },
      step: { type: 'string', enum: ['VALIDATION', 'ENRICHMENT', 'DISTRIBUTION', 'REPROCESS'] },
      status: { type: 'string', enum: ['STARTED', 'COMPLETED', 'FAILED'] },
      message: { type: 'string' },
      metadata: { type: 'object', additionalProperties: true },
      createdAt: { type: 'string', format: 'date-time' },
    },
  },
  {
    $id: 'Event',
    type: 'object',
    properties: {
      id: { type: 'string', format: 'uuid' },
      externalId: { type: 'string' },
      type: { type: 'string', enum: eventTypeEnum },
      payload: { type: 'object', additionalProperties: true },
      partnerId: { type: 'string' },
      timestamp: { type: 'string', format: 'date-time' },
      status: { type: 'string', enum: eventStatusEnum },
      retryCount: { type: 'integer', minimum: 0 },
      enrichedData: { type: 'object', additionalProperties: true, nullable: true },
      errorMessage: { type: 'string', nullable: true },
      createdAt: { type: 'string', format: 'date-time' },
      updatedAt: { type: 'string', format: 'date-time' },
    },
  },
  {
    $id: 'EventWithHistory',
    type: 'object',
    properties: {
      id: { type: 'string', format: 'uuid' },
      externalId: { type: 'string' },
      type: { type: 'string', enum: eventTypeEnum },
      payload: { type: 'object', additionalProperties: true },
      partnerId: { type: 'string' },
      timestamp: { type: 'string', format: 'date-time' },
      status: { type: 'string', enum: eventStatusEnum },
      retryCount: { type: 'integer', minimum: 0 },
      enrichedData: { type: 'object', additionalProperties: true, nullable: true },
      errorMessage: { type: 'string', nullable: true },
      createdAt: { type: 'string', format: 'date-time' },
      updatedAt: { type: 'string', format: 'date-time' },
      history: {
        type: 'array',
        items: { $ref: 'ProcessingHistoryEntry#' },
      },
    },
  },
  {
    $id: 'Pagination',
    type: 'object',
    properties: {
      total: { type: 'integer' },
      page: { type: 'integer' },
      limit: { type: 'integer' },
      totalPages: { type: 'integer' },
    },
  },
  {
    $id: 'EventListResponse',
    type: 'object',
    properties: {
      data: {
        type: 'array',
        items: { $ref: 'Event#' },
      },
      pagination: { $ref: 'Pagination#' },
    },
  },
  {
    $id: 'ReprocessResponse',
    type: 'object',
    properties: {
      id: { type: 'string', format: 'uuid' },
      status: { type: 'string', enum: ['REPROCESSING'] },
      message: { type: 'string' },
    },
  },
  {
    $id: 'QueueStats',
    type: 'object',
    properties: {
      processing: {
        type: 'object',
        properties: {
          waiting: { type: 'integer' },
          active: { type: 'integer' },
          failed: { type: 'integer' },
          completed: { type: 'integer' },
        },
      },
      deadLetter: {
        type: 'object',
        properties: {
          waiting: { type: 'integer' },
        },
      },
    },
  },
  {
    $id: 'StatisticsResponse',
    type: 'object',
    properties: {
      total: { type: 'integer' },
      byStatus: { type: 'object', additionalProperties: { type: 'integer' } },
      byType: { type: 'object', additionalProperties: { type: 'integer' } },
      byPartner: { type: 'object', additionalProperties: { type: 'integer' } },
      deadLetterCount: { type: 'integer' },
      averageProcessingTimeMs: { type: 'number' },
      queues: { $ref: 'QueueStats#' },
    },
  },
  {
    $id: 'HealthResponse',
    type: 'object',
    properties: {
      status: { type: 'string', enum: ['healthy', 'degraded'] },
      timestamp: { type: 'string', format: 'date-time' },
      checks: {
        type: 'object',
        properties: {
          database: { type: 'string', enum: ['healthy', 'unhealthy', 'unknown'] },
          redis: { type: 'string', enum: ['healthy', 'unhealthy', 'unknown'] },
        },
      },
    },
  },
];

export const payloadRulesByType: Record<string, string> = {
  VENDA: 'Requer `orderId` (string) e `amount` (number > 0)',
  DEVOLUCAO: 'Requer `orderId` (string) e `reason` (string)',
  ATUALIZACAO_ESTOQUE: 'Requer `productId` (string) e `quantity` (number)',
  PEDIDO_CRIADO: 'Requer `orderId` (string)',
  PEDIDO_CANCELADO: 'Requer `orderId` (string)',
  PAGAMENTO_CONFIRMADO: 'Requer `paymentId` (string) e `amount` (number)',
};

export function registerSwaggerSchemas(app: { addSchema: (schema: object) => void }): void {
  for (const schema of swaggerSchemas) {
    app.addSchema(schema);
  }
}
