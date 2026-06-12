import { describe, it, expect } from 'vitest';
import { EventValidator } from '../src/application/services/event-validator.service.js';
import { EventType } from '../src/domain/enums/index.js';
import { ValidationError } from '../src/domain/errors/index.js';

describe('EventValidator', () => {
  const validator = new EventValidator();

  const validVenda = {
    externalId: 'ext-001',
    type: EventType.VENDA,
    payload: { orderId: 'ORD-123', amount: 150.0 },
    partnerId: 'partner-001',
  };

  it('deve validar evento VENDA válido', () => {
    const result = validator.validate(validVenda);
    expect(result.valid).toBe(true);
    expect(result.errors).toHaveLength(0);
  });

  it('deve rejeitar VENDA sem orderId', () => {
    const result = validator.validate({
      ...validVenda,
      payload: { amount: 100 },
    });
    expect(result.valid).toBe(false);
    expect(result.errors.some((e) => e.includes('orderId'))).toBe(true);
  });

  it('deve rejeitar VENDA com amount inválido', () => {
    const result = validator.validate({
      ...validVenda,
      payload: { orderId: 'ORD-123', amount: -10 },
    });
    expect(result.valid).toBe(false);
  });

  it('deve rejeitar DEVOLUCAO sem reason', () => {
    const result = validator.validate({
      externalId: 'ext-002',
      type: EventType.DEVOLUCAO,
      payload: { orderId: 'ORD-123' },
      partnerId: 'partner-001',
    });
    expect(result.valid).toBe(false);
    expect(result.errors.some((e) => e.includes('reason'))).toBe(true);
  });

  it('deve rejeitar ATUALIZACAO_ESTOQUE sem productId', () => {
    const result = validator.validate({
      externalId: 'ext-003',
      type: EventType.ATUALIZACAO_ESTOQUE,
      payload: { quantity: 10 },
      partnerId: 'partner-001',
    });
    expect(result.valid).toBe(false);
  });

  it('deve rejeitar payload vazio', () => {
    const result = validator.validate({
      ...validVenda,
      payload: {},
    });
    expect(result.valid).toBe(false);
  });

  it('deve rejeitar timestamp no futuro', () => {
    const futureDate = new Date(Date.now() + 86400000).toISOString();
    const result = validator.validate({
      ...validVenda,
      timestamp: futureDate,
    });
    expect(result.valid).toBe(false);
    expect(result.errors.some((e) => e.includes('futuro'))).toBe(true);
  });

  it('deve lançar ValidationError via assertValid', () => {
    expect(() =>
      validator.assertValid({ ...validVenda, payload: {} })
    ).toThrow(ValidationError);
  });
});
