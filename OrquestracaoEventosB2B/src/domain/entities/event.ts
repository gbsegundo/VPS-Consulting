import { EventStatus, EventType } from '../enums/index.js';

export interface Event {
  id: string;
  externalId: string;
  type: EventType;
  payload: Record<string, unknown>;
  partnerId: string;
  timestamp: Date;
  status: EventStatus;
  retryCount: number;
  enrichedData?: Record<string, unknown>;
  errorMessage?: string;
  createdAt: Date;
  updatedAt: Date;
}

export interface ProcessingHistoryEntry {
  id: string;
  eventId: string;
  step: string;
  status: string;
  message?: string;
  metadata?: Record<string, unknown>;
  createdAt: Date;
}

export interface EventStatistics {
  total: number;
  byStatus: Record<string, number>;
  byType: Record<string, number>;
  byPartner: Record<string, number>;
  deadLetterCount: number;
  averageProcessingTimeMs: number;
}

export interface CreateEventInput {
  externalId: string;
  type: EventType;
  payload: Record<string, unknown>;
  partnerId: string;
  timestamp?: string;
}

export interface PaginatedResult<T> {
  data: T[];
  total: number;
  page: number;
  limit: number;
}
