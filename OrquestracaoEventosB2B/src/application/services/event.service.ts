import { Job } from 'bullmq';
import { v4 as uuidv4 } from 'uuid';
import { appConfig } from '../../config/index.js';
import { CreateEventInput, Event } from '../../domain/entities/event.js';
import {
  EventStatus,
  ProcessingStep,
  ProcessingStepStatus,
} from '../../domain/enums/index.js';
import {
  ConflictError,
  IdempotencyConflictError,
  NotFoundError,
} from '../../domain/errors/index.js';
import { EventRepository } from '../../infrastructure/database/event.repository.js';
import { IdempotencyStore } from '../../infrastructure/redis/client.js';
import {
  enqueueEvent,
  moveToDeadLetter,
  reprocessFromDeadLetter,
  EventJobData,
} from '../../infrastructure/queue/event.queue.js';
import { createChildLogger } from '../../infrastructure/logging/logger.js';
import {
  eventsProcessedTotal,
  eventsProcessingDuration,
  eventsRetryTotal,
  eventsDeadLetterTotal,
  eventsReceivedTotal,
} from '../../infrastructure/metrics/prometheus.js';
import { EventValidator } from './event-validator.service.js';
import {
  EventEnrichmentService,
  DownstreamDistributor,
  DownstreamError,
} from './event-enrichment.service.js';

export class EventService {
  private readonly repository = new EventRepository();
  private readonly validator = new EventValidator();
  private readonly enrichmentService = new EventEnrichmentService();
  private readonly distributor = new DownstreamDistributor(appConfig.downstreamFailureRate);
  private readonly idempotencyStore = new IdempotencyStore(appConfig.idempotencyTtlSeconds);

  async receiveEvent(
    input: CreateEventInput,
    idempotencyKey?: string
  ): Promise<Event> {
    const log = createChildLogger({ partnerId: input.partnerId, externalId: input.externalId });

    this.validator.assertValid(input);

    const existingByExternal = await this.repository.findByPartnerAndExternalId(
      input.partnerId,
      input.externalId
    );
    if (existingByExternal) {
      throw new ConflictError(
        `Evento com externalId '${input.externalId}' já existe para o parceiro '${input.partnerId}'`
      );
    }

    const eventId = uuidv4();
    let idempotencyReserved = false;

    if (idempotencyKey) {
      const reservation = await this.idempotencyStore.reserve(idempotencyKey, eventId);
      if (reservation.status === 'conflict') {
        log.info({ eventId: reservation.eventId }, 'Evento idempotente - chave já reservada');
        throw new IdempotencyConflictError(reservation.eventId);
      }
      idempotencyReserved = true;
    }

    try {
      const event = await this.repository.create({
        id: eventId,
        externalId: input.externalId,
        type: input.type,
        payload: input.payload,
        partnerId: input.partnerId,
        timestamp: input.timestamp ? new Date(input.timestamp) : new Date(),
      });

      if (idempotencyKey) {
        await this.repository.storeIdempotencyKey(
          idempotencyKey,
          event.id,
          appConfig.idempotencyTtlSeconds
        );
      }

      await this.repository.addProcessingHistory(
        event.id,
        ProcessingStep.VALIDATION,
        ProcessingStepStatus.COMPLETED,
        'Evento recebido e validado com sucesso'
      );

      await enqueueEvent(event.id);

      eventsReceivedTotal.inc({ type: event.type, partner_id: event.partnerId });
      log.info({ eventId: event.id }, 'Evento recebido e enfileirado');

      return event;
    } catch (error) {
      if (idempotencyReserved && idempotencyKey) {
        await this.idempotencyStore.release(idempotencyKey);
      }
      throw error;
    }
  }

  async getEventStatus(eventId: string): Promise<Event & { history: Awaited<ReturnType<EventRepository['getProcessingHistory']>> }> {
    const event = await this.repository.findById(eventId);
    if (!event) {
      throw new NotFoundError(`Evento '${eventId}' não encontrado`);
    }
    const history = await this.repository.getProcessingHistory(eventId);
    return { ...event, history };
  }

  async listEvents(filters: {
    status?: string;
    type?: string;
    partnerId?: string;
    page: number;
    limit: number;
  }) {
    return this.repository.findMany(filters);
  }

  async listDeadLetterEvents(page: number, limit: number) {
    return this.repository.findDeadLetterEvents(page, limit);
  }

  async reprocessEvent(eventId: string): Promise<Event> {
    const event = await this.repository.findById(eventId);
    if (!event) {
      throw new NotFoundError(`Evento '${eventId}' não encontrado`);
    }

    if (
      event.status !== EventStatus.FAILED &&
      event.status !== EventStatus.DEAD_LETTER
    ) {
      throw new ConflictError(
        `Evento '${eventId}' não está em estado reprocessável (status atual: ${event.status})`
      );
    }

    await this.repository.updateStatus(eventId, EventStatus.REPROCESSING, {
      retryCount: 0,
      errorMessage: undefined,
    });

    await this.repository.addProcessingHistory(
      eventId,
      'REPROCESS',
      ProcessingStepStatus.STARTED,
      'Reprocessamento manual iniciado'
    );

    if (event.status === EventStatus.DEAD_LETTER) {
      await reprocessFromDeadLetter(eventId);
    } else {
      await enqueueEvent(eventId, { isReprocess: true });
    }

    const updated = await this.repository.findById(eventId);
    return updated!;
  }

  async getStatistics() {
    return this.repository.getStatistics();
  }

  async processEventJob(job: Job<EventJobData>): Promise<void> {
    const { eventId, isReprocess } = job.data;
    const attempt = job.attemptsMade + 1;
    const log = createChildLogger({ eventId, attempt, jobId: job.id });
    const endTimer = eventsProcessingDuration.startTimer({ type: 'unknown' });

    let event = await this.repository.findById(eventId);
    if (!event) {
      log.error('Evento não encontrado para processamento');
      return;
    }

    endTimer({ type: event.type });
    log.info({ type: event.type, isReprocess }, 'Iniciando processamento do evento');

    try {
      await this.repository.updateStatus(eventId, EventStatus.VALIDATING);
      await this.repository.addProcessingHistory(
        eventId,
        ProcessingStep.VALIDATION,
        ProcessingStepStatus.STARTED,
        `Tentativa ${attempt}`
      );

      const validation = this.validator.validate({
        externalId: event.externalId,
        type: event.type,
        payload: event.payload,
        partnerId: event.partnerId,
        timestamp: event.timestamp.toISOString(),
      });

      if (!validation.valid) {
        throw new Error(`Validação falhou: ${validation.errors.join(', ')}`);
      }

      await this.repository.addProcessingHistory(
        eventId,
        ProcessingStep.VALIDATION,
        ProcessingStepStatus.COMPLETED
      );

      await this.repository.updateStatus(eventId, EventStatus.ENRICHING);
      await this.repository.addProcessingHistory(
        eventId,
        ProcessingStep.ENRICHMENT,
        ProcessingStepStatus.STARTED
      );

      const enrichedData = this.enrichmentService.enrich(event);
      await this.repository.updateStatus(eventId, EventStatus.ENRICHING, {
        enrichedData: enrichedData as unknown as Record<string, unknown>,
      });

      await this.repository.addProcessingHistory(
        eventId,
        ProcessingStep.ENRICHMENT,
        ProcessingStepStatus.COMPLETED,
        undefined,
        { downstreamServices: enrichedData.downstreamServices }
      );

      await this.repository.updateStatus(eventId, EventStatus.DISTRIBUTING);
      await this.repository.addProcessingHistory(
        eventId,
        ProcessingStep.DISTRIBUTION,
        ProcessingStepStatus.STARTED
      );

      event = (await this.repository.findById(eventId))!;
      const distributionResult = await this.distributor.distribute(event, enrichedData);

      await this.repository.addProcessingHistory(
        eventId,
        ProcessingStep.DISTRIBUTION,
        ProcessingStepStatus.COMPLETED,
        undefined,
        { results: distributionResult.results }
      );

      await this.repository.updateStatus(eventId, EventStatus.COMPLETED);
      eventsProcessedTotal.inc({ status: 'completed', type: event.type });
      log.info('Evento processado com sucesso');
    } catch (error) {
      const errorMessage = error instanceof Error ? error.message : 'Erro desconhecido';
      const isLastAttempt = attempt >= appConfig.retry.maxAttempts;

      log.error({ err: error, isLastAttempt }, 'Falha no processamento');

      if (error instanceof DownstreamError) {
        await this.repository.addProcessingHistory(
          eventId,
          ProcessingStep.DISTRIBUTION,
          ProcessingStepStatus.FAILED,
          errorMessage,
          { partialResults: error.partialResults, service: error.service }
        );
      }

      if (isLastAttempt) {
        await this.repository.updateStatus(eventId, EventStatus.DEAD_LETTER, {
          errorMessage,
          retryCount: attempt,
        });
        await moveToDeadLetter(eventId, attempt);
        eventsDeadLetterTotal.inc({ type: event!.type });
        log.warn('Evento movido para dead-letter após esgotar tentativas');
      } else {
        await this.repository.updateStatus(eventId, EventStatus.FAILED, {
          errorMessage,
          retryCount: attempt,
        });
        eventsRetryTotal.inc({ type: event!.type });
        throw error;
      }

      eventsProcessedTotal.inc({ status: 'failed', type: event!.type });
    }
  }
}

export const eventService = new EventService();
