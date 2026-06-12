import { z } from 'zod';
import { EventType } from '../enums/index.js';

const payloadSchema = z.record(z.unknown()).refine(
  (data) => Object.keys(data).length > 0,
  { message: 'Payload não pode ser vazio' }
);

export const createEventSchema = z.object({
  externalId: z
    .string()
    .min(1, 'externalId é obrigatório')
    .max(255, 'externalId deve ter no máximo 255 caracteres'),
  type: z.nativeEnum(EventType, {
    errorMap: () => ({ message: 'Tipo de evento inválido' }),
  }),
  payload: payloadSchema,
  partnerId: z
    .string()
    .min(1, 'partnerId é obrigatório')
    .max(100, 'partnerId deve ter no máximo 100 caracteres'),
  timestamp: z
    .string()
    .datetime({ message: 'timestamp deve estar no formato ISO 8601' })
    .optional(),
});

export type CreateEventDto = z.infer<typeof createEventSchema>;

export const eventQuerySchema = z.object({
  status: z.string().optional(),
  type: z.string().optional(),
  partnerId: z.string().optional(),
  page: z.coerce.number().int().min(1).default(1),
  limit: z.coerce.number().int().min(1).max(100).default(20),
});

export type EventQueryDto = z.infer<typeof eventQuerySchema>;

const businessRules: Record<EventType, (payload: Record<string, unknown>) => string | null> = {
  [EventType.VENDA]: (payload) => {
    if (!payload.orderId) return 'VENDA requer campo orderId no payload';
    if (!payload.amount || typeof payload.amount !== 'number' || payload.amount <= 0) {
      return 'VENDA requer campo amount numérico positivo';
    }
    return null;
  },
  [EventType.DEVOLUCAO]: (payload) => {
    if (!payload.orderId) return 'DEVOLUCAO requer campo orderId no payload';
    if (!payload.reason) return 'DEVOLUCAO requer campo reason no payload';
    return null;
  },
  [EventType.ATUALIZACAO_ESTOQUE]: (payload) => {
    if (!payload.productId) return 'ATUALIZACAO_ESTOQUE requer campo productId no payload';
    if (payload.quantity === undefined || typeof payload.quantity !== 'number') {
      return 'ATUALIZACAO_ESTOQUE requer campo quantity numérico';
    }
    return null;
  },
  [EventType.PEDIDO_CRIADO]: (payload) => {
    if (!payload.orderId) return 'PEDIDO_CRIADO requer campo orderId no payload';
    return null;
  },
  [EventType.PEDIDO_CANCELADO]: (payload) => {
    if (!payload.orderId) return 'PEDIDO_CANCELADO requer campo orderId no payload';
    return null;
  },
  [EventType.PAGAMENTO_CONFIRMADO]: (payload) => {
    if (!payload.paymentId) return 'PAGAMENTO_CONFIRMADO requer campo paymentId no payload';
    if (!payload.amount || typeof payload.amount !== 'number') {
      return 'PAGAMENTO_CONFIRMADO requer campo amount numérico';
    }
    return null;
  },
};

export function validateBusinessRules(
  type: EventType,
  payload: Record<string, unknown>
): string | null {
  const rule = businessRules[type];
  return rule ? rule(payload) : null;
}
