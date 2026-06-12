import { PoolClient } from 'pg';
import { Event, EventStatistics, ProcessingHistoryEntry } from '../../domain/entities/event.js';
import { EventStatus, EventType } from '../../domain/enums/index.js';
import { query, queryOne } from '../database/client.js';

interface EventRow {
  id: string;
  external_id: string;
  type: string;
  payload: Record<string, unknown>;
  partner_id: string;
  timestamp: Date;
  status: string;
  retry_count: number;
  enriched_data: Record<string, unknown> | null;
  error_message: string | null;
  created_at: Date;
  updated_at: Date;
}

interface HistoryRow {
  id: string;
  event_id: string;
  step: string;
  status: string;
  message: string | null;
  metadata: Record<string, unknown> | null;
  created_at: Date;
}

function mapEventRow(row: EventRow): Event {
  return {
    id: row.id,
    externalId: row.external_id,
    type: row.type as EventType,
    payload: row.payload,
    partnerId: row.partner_id,
    timestamp: row.timestamp,
    status: row.status as EventStatus,
    retryCount: row.retry_count,
    enrichedData: row.enriched_data ?? undefined,
    errorMessage: row.error_message ?? undefined,
    createdAt: row.created_at,
    updatedAt: row.updated_at,
  };
}

function mapHistoryRow(row: HistoryRow): ProcessingHistoryEntry {
  return {
    id: row.id,
    eventId: row.event_id,
    step: row.step,
    status: row.status,
    message: row.message ?? undefined,
    metadata: row.metadata ?? undefined,
    createdAt: row.created_at,
  };
}

export class EventRepository {
  async create(
    data: {
      id: string;
      externalId: string;
      type: EventType;
      payload: Record<string, unknown>;
      partnerId: string;
      timestamp: Date;
    },
    client?: PoolClient
  ): Promise<Event> {
    const sql = `
      INSERT INTO events (id, external_id, type, payload, partner_id, timestamp, status)
      VALUES ($1, $2, $3, $4, $5, $6, $7)
      RETURNING *
    `;
    const params = [
      data.id,
      data.externalId,
      data.type,
      JSON.stringify(data.payload),
      data.partnerId,
      data.timestamp,
      EventStatus.RECEIVED,
    ];

    if (client) {
      const result = await client.query<EventRow>(sql, params);
      return mapEventRow(result.rows[0]);
    }

    const row = await queryOne<EventRow>(sql, params);
    if (!row) throw new Error('Falha ao criar evento');
    return mapEventRow(row);
  }

  async findById(id: string): Promise<Event | null> {
    const row = await queryOne<EventRow>('SELECT * FROM events WHERE id = $1', [id]);
    return row ? mapEventRow(row) : null;
  }

  async findByPartnerAndExternalId(
    partnerId: string,
    externalId: string
  ): Promise<Event | null> {
    const row = await queryOne<EventRow>(
      'SELECT * FROM events WHERE partner_id = $1 AND external_id = $2',
      [partnerId, externalId]
    );
    return row ? mapEventRow(row) : null;
  }

  async updateStatus(
    id: string,
    status: EventStatus,
    extras?: {
      enrichedData?: Record<string, unknown>;
      errorMessage?: string;
      retryCount?: number;
    }
  ): Promise<Event | null> {
    const sets = ['status = $2', 'updated_at = NOW()'];
    const params: unknown[] = [id, status];
    let paramIndex = 3;

    if (extras?.enrichedData !== undefined) {
      sets.push(`enriched_data = $${paramIndex++}`);
      params.push(JSON.stringify(extras.enrichedData));
    }
    if (extras?.errorMessage !== undefined) {
      sets.push(`error_message = $${paramIndex++}`);
      params.push(extras.errorMessage);
    }
    if (extras?.retryCount !== undefined) {
      sets.push(`retry_count = $${paramIndex++}`);
      params.push(extras.retryCount);
    }

    const row = await queryOne<EventRow>(
      `UPDATE events SET ${sets.join(', ')} WHERE id = $1 RETURNING *`,
      params
    );
    return row ? mapEventRow(row) : null;
  }

  async findMany(filters: {
    status?: string;
    type?: string;
    partnerId?: string;
    page: number;
    limit: number;
  }): Promise<{ events: Event[]; total: number }> {
    const conditions: string[] = [];
    const params: unknown[] = [];
    let paramIndex = 1;

    if (filters.status) {
      conditions.push(`status = $${paramIndex++}`);
      params.push(filters.status);
    }
    if (filters.type) {
      conditions.push(`type = $${paramIndex++}`);
      params.push(filters.type);
    }
    if (filters.partnerId) {
      conditions.push(`partner_id = $${paramIndex++}`);
      params.push(filters.partnerId);
    }

    const where = conditions.length > 0 ? `WHERE ${conditions.join(' AND ')}` : '';
    const offset = (filters.page - 1) * filters.limit;

    const countRow = await queryOne<{ count: string }>(
      `SELECT COUNT(*) as count FROM events ${where}`,
      params
    );
    const total = parseInt(countRow?.count ?? '0', 10);

    const rows = await query<EventRow>(
      `SELECT * FROM events ${where} ORDER BY created_at DESC LIMIT $${paramIndex++} OFFSET $${paramIndex}`,
      [...params, filters.limit, offset]
    );

    return { events: rows.map(mapEventRow), total };
  }

  async findDeadLetterEvents(page: number, limit: number): Promise<{ events: Event[]; total: number }> {
    return this.findMany({ status: EventStatus.DEAD_LETTER, page, limit });
  }

  async addProcessingHistory(
    eventId: string,
    step: string,
    status: string,
    message?: string,
    metadata?: Record<string, unknown>
  ): Promise<ProcessingHistoryEntry> {
    const row = await queryOne<HistoryRow>(
      `INSERT INTO processing_history (event_id, step, status, message, metadata)
       VALUES ($1, $2, $3, $4, $5) RETURNING *`,
      [eventId, step, status, message ?? null, metadata ? JSON.stringify(metadata) : null]
    );
    if (!row) throw new Error('Falha ao registrar histórico');
    return mapHistoryRow(row);
  }

  async getProcessingHistory(eventId: string): Promise<ProcessingHistoryEntry[]> {
    const rows = await query<HistoryRow>(
      'SELECT * FROM processing_history WHERE event_id = $1 ORDER BY created_at ASC',
      [eventId]
    );
    return rows.map(mapHistoryRow);
  }

  async getStatistics(): Promise<EventStatistics> {
    const [totalRow, statusRows, typeRows, partnerRows, deadLetterRow, avgTimeRow] =
      await Promise.all([
        queryOne<{ count: string }>('SELECT COUNT(*) as count FROM events'),
        query<{ status: string; count: string }>(
          'SELECT status, COUNT(*) as count FROM events GROUP BY status'
        ),
        query<{ type: string; count: string }>(
          'SELECT type, COUNT(*) as count FROM events GROUP BY type'
        ),
        query<{ partner_id: string; count: string }>(
          'SELECT partner_id, COUNT(*) as count FROM events GROUP BY partner_id'
        ),
        queryOne<{ count: string }>(
          "SELECT COUNT(*) as count FROM events WHERE status = 'DEAD_LETTER'"
        ),
        queryOne<{ avg_ms: string | null }>(`
          SELECT AVG(
            EXTRACT(EPOCH FROM (updated_at - created_at)) * 1000
          ) as avg_ms
          FROM events
          WHERE status = 'COMPLETED'
        `),
      ]);

    const byStatus: Record<string, number> = {};
    for (const row of statusRows) {
      byStatus[row.status] = parseInt(row.count, 10);
    }

    const byType: Record<string, number> = {};
    for (const row of typeRows) {
      byType[row.type] = parseInt(row.count, 10);
    }

    const byPartner: Record<string, number> = {};
    for (const row of partnerRows) {
      byPartner[row.partner_id] = parseInt(row.count, 10);
    }

    return {
      total: parseInt(totalRow?.count ?? '0', 10),
      byStatus,
      byType,
      byPartner,
      deadLetterCount: parseInt(deadLetterRow?.count ?? '0', 10),
      averageProcessingTimeMs: parseFloat(avgTimeRow?.avg_ms ?? '0') || 0,
    };
  }

  async storeIdempotencyKey(key: string, eventId: string, ttlSeconds: number): Promise<boolean> {
    const row = await queryOne<{ key: string }>(
      `INSERT INTO idempotency_keys (key, event_id, expires_at)
       VALUES ($1, $2, NOW() + INTERVAL '1 second' * $3)
       ON CONFLICT (key) DO NOTHING
       RETURNING key`,
      [key, eventId, ttlSeconds]
    );
    return row !== null;
  }

  async getIdempotencyEventId(key: string): Promise<string | null> {
    const row = await queryOne<{ event_id: string }>(
      `SELECT event_id FROM idempotency_keys
       WHERE key = $1 AND expires_at > NOW()`,
      [key]
    );
    return row?.event_id ?? null;
  }
}
