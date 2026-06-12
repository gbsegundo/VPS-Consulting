import { Event, CreateEventInput } from '../../domain/entities/event.js';
import { EventType } from '../../domain/enums/index.js';

const PARTNER_NAMES: Record<string, string> = {
  'partner-001': 'TechSupply Corp',
  'partner-002': 'GlobalRetail Ltd',
  'partner-003': 'MegaDistribuidora SA',
};

const DOWNSTREAM_SERVICES: Record<EventType, string[]> = {
  [EventType.VENDA]: ['billing-service', 'inventory-service', 'notification-service'],
  [EventType.DEVOLUCAO]: ['billing-service', 'inventory-service', 'crm-service'],
  [EventType.ATUALIZACAO_ESTOQUE]: ['inventory-service', 'catalog-service'],
  [EventType.PEDIDO_CRIADO]: ['order-service', 'notification-service'],
  [EventType.PEDIDO_CANCELADO]: ['order-service', 'billing-service', 'inventory-service'],
  [EventType.PAGAMENTO_CONFIRMADO]: ['billing-service', 'order-service', 'notification-service'],
};

export interface EnrichedEventData {
  partnerName: string;
  processedAt: string;
  downstreamServices: string[];
  correlationId: string;
  priority: 'high' | 'normal' | 'low';
  metadata: Record<string, unknown>;
}

export class EventEnrichmentService {
  enrich(event: Event): EnrichedEventData {
    const partnerName = PARTNER_NAMES[event.partnerId] ?? `Parceiro ${event.partnerId}`;
    const downstreamServices = DOWNSTREAM_SERVICES[event.type] ?? ['default-service'];
    const priority = this.calculatePriority(event);

    return {
      partnerName,
      processedAt: new Date().toISOString(),
      downstreamServices,
      correlationId: `${event.partnerId}-${event.externalId}`,
      priority,
      metadata: {
        eventType: event.type,
        originalTimestamp: event.timestamp.toISOString(),
        payloadSize: JSON.stringify(event.payload).length,
      },
    };
  }

  private calculatePriority(event: Event): 'high' | 'normal' | 'low' {
    if (
      event.type === EventType.PAGAMENTO_CONFIRMADO ||
      event.type === EventType.PEDIDO_CANCELADO
    ) {
      return 'high';
    }
    if (event.type === EventType.ATUALIZACAO_ESTOQUE) {
      return 'low';
    }
    return 'normal';
  }
}

export class DownstreamDistributor {
  constructor(private readonly failureRate: number = 0.1) {}

  async distribute(
    _event: Event,
    enrichedData: EnrichedEventData
  ): Promise<{ success: boolean; results: Array<{ service: string; status: string }> }> {
    const results: Array<{ service: string; status: string }> = [];

    for (const service of enrichedData.downstreamServices) {
      await this.simulateNetworkLatency();

      const shouldFail = Math.random() < this.failureRate;
      if (shouldFail) {
        results.push({ service, status: 'FAILED' });
        throw new DownstreamError(
          `Falha ao distribuir para ${service}`,
          service,
          results
        );
      }

      results.push({ service, status: 'DELIVERED' });
    }

    return { success: true, results };
  }

  private async simulateNetworkLatency(): Promise<void> {
    const delay = Math.random() * 50 + 10;
    await new Promise((resolve) => setTimeout(resolve, delay));
  }
}

export class DownstreamError extends Error {
  constructor(
    message: string,
    public readonly service: string,
    public readonly partialResults: Array<{ service: string; status: string }>
  ) {
    super(message);
    this.name = 'DownstreamError';
  }
}

export function buildCreateEventInput(dto: CreateEventInput): CreateEventInput {
  return {
    ...dto,
    timestamp: dto.timestamp ?? new Date().toISOString(),
  };
}
