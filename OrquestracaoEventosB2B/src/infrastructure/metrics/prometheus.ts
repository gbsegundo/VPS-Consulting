import { Counter, Histogram, Registry, collectDefaultMetrics } from 'prom-client';

const registry = new Registry();
collectDefaultMetrics({ register: registry });

export const eventsReceivedTotal = new Counter({
  name: 'events_received_total',
  help: 'Total de eventos recebidos',
  labelNames: ['type', 'partner_id'] as const,
  registers: [registry],
});

export const eventsProcessedTotal = new Counter({
  name: 'events_processed_total',
  help: 'Total de eventos processados',
  labelNames: ['status', 'type'] as const,
  registers: [registry],
});

export const eventsProcessingDuration = new Histogram({
  name: 'events_processing_duration_seconds',
  help: 'Duração do processamento de eventos em segundos',
  labelNames: ['type'] as const,
  buckets: [0.01, 0.05, 0.1, 0.25, 0.5, 1, 2.5, 5, 10],
  registers: [registry],
});

export const eventsRetryTotal = new Counter({
  name: 'events_retry_total',
  help: 'Total de retries de eventos',
  labelNames: ['type'] as const,
  registers: [registry],
});

export const eventsDeadLetterTotal = new Counter({
  name: 'events_dead_letter_total',
  help: 'Total de eventos movidos para dead-letter',
  labelNames: ['type'] as const,
  registers: [registry],
});

export const httpRequestsTotal = new Counter({
  name: 'http_requests_total',
  help: 'Total de requisições HTTP',
  labelNames: ['method', 'route', 'status_code'] as const,
  registers: [registry],
});

export const httpRequestDuration = new Histogram({
  name: 'http_request_duration_seconds',
  help: 'Duração das requisições HTTP em segundos',
  labelNames: ['method', 'route'] as const,
  buckets: [0.005, 0.01, 0.025, 0.05, 0.1, 0.25, 0.5, 1, 2.5],
  registers: [registry],
});

export function getMetricsRegistry(): Registry {
  return registry;
}

export async function getMetrics(): Promise<string> {
  return registry.metrics();
}

export function getMetricsContentType(): string {
  return registry.contentType;
}
