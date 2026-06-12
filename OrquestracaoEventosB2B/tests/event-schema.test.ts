import { describe, it, expect } from 'vitest';
import { createEventSchema } from '../src/domain/schemas/event.schema.js';

describe('createEventSchema', () => {
  it('deve validar payload correto', () => {
    const result = createEventSchema.safeParse({
      externalId: 'ext-001',
      type: 'VENDA',
      payload: { orderId: 'ORD-123', amount: 100 },
      partnerId: 'partner-001',
    });
    expect(result.success).toBe(true);
  });

  it('deve rejeitar tipo inválido', () => {
    const result = createEventSchema.safeParse({
      externalId: 'ext-001',
      type: 'TIPO_INVALIDO',
      payload: { foo: 'bar' },
      partnerId: 'partner-001',
    });
    expect(result.success).toBe(false);
  });

  it('deve rejeitar externalId vazio', () => {
    const result = createEventSchema.safeParse({
      externalId: '',
      type: 'VENDA',
      payload: { orderId: 'ORD-123' },
      partnerId: 'partner-001',
    });
    expect(result.success).toBe(false);
  });

  it('deve aceitar timestamp ISO 8601 opcional', () => {
    const result = createEventSchema.safeParse({
      externalId: 'ext-001',
      type: 'VENDA',
      payload: { orderId: 'ORD-123', amount: 50 },
      partnerId: 'partner-001',
      timestamp: '2024-06-15T12:00:00.000Z',
    });
    expect(result.success).toBe(true);
  });
});
