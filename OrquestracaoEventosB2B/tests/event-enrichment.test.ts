import { describe, it, expect } from 'vitest';
import { EventEnrichmentService } from '../src/application/services/event-enrichment.service.js';
import { EventType, EventStatus } from '../src/domain/enums/index.js';
import { Event } from '../src/domain/entities/event.js';

describe('EventEnrichmentService', () => {
  const service = new EventEnrichmentService();

  const baseEvent: Event = {
    id: '550e8400-e29b-41d4-a716-446655440000',
    externalId: 'ext-001',
    type: EventType.VENDA,
    payload: { orderId: 'ORD-123', amount: 150 },
    partnerId: 'partner-001',
    timestamp: new Date('2024-01-15T10:00:00Z'),
    status: EventStatus.RECEIVED,
    retryCount: 0,
    createdAt: new Date(),
    updatedAt: new Date(),
  };

  it('deve enriquecer evento com nome do parceiro', () => {
    const enriched = service.enrich(baseEvent);
    expect(enriched.partnerName).toBe('TechSupply Corp');
  });

  it('deve definir serviços downstream corretos para VENDA', () => {
    const enriched = service.enrich(baseEvent);
    expect(enriched.downstreamServices).toContain('billing-service');
    expect(enriched.downstreamServices).toContain('inventory-service');
  });

  it('deve gerar correlationId único', () => {
    const enriched = service.enrich(baseEvent);
    expect(enriched.correlationId).toBe('partner-001-ext-001');
  });

  it('deve atribuir prioridade alta para PAGAMENTO_CONFIRMADO', () => {
    const enriched = service.enrich({
      ...baseEvent,
      type: EventType.PAGAMENTO_CONFIRMADO,
    });
    expect(enriched.priority).toBe('high');
  });

  it('deve atribuir prioridade baixa para ATUALIZACAO_ESTOQUE', () => {
    const enriched = service.enrich({
      ...baseEvent,
      type: EventType.ATUALIZACAO_ESTOQUE,
    });
    expect(enriched.priority).toBe('low');
  });

  it('deve usar nome genérico para parceiro desconhecido', () => {
    const enriched = service.enrich({
      ...baseEvent,
      partnerId: 'partner-unknown',
    });
    expect(enriched.partnerName).toBe('Parceiro partner-unknown');
  });
});
