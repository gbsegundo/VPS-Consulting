import { getPool } from './client.js';
import { runDatabaseBootstrap } from './database-setup.js';
import { logger } from '../logging/logger.js';

const migrations = `
CREATE TABLE IF NOT EXISTS events (
  id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
  external_id VARCHAR(255) NOT NULL,
  type VARCHAR(50) NOT NULL,
  payload JSONB NOT NULL,
  partner_id VARCHAR(100) NOT NULL,
  timestamp TIMESTAMPTZ NOT NULL,
  status VARCHAR(30) NOT NULL DEFAULT 'RECEIVED',
  retry_count INTEGER NOT NULL DEFAULT 0,
  enriched_data JSONB,
  error_message TEXT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  CONSTRAINT uq_events_partner_external UNIQUE (partner_id, external_id)
);

CREATE TABLE IF NOT EXISTS processing_history (
  id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
  event_id UUID NOT NULL REFERENCES events(id) ON DELETE CASCADE,
  step VARCHAR(30) NOT NULL,
  status VARCHAR(20) NOT NULL,
  message TEXT,
  metadata JSONB,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS idempotency_keys (
  key VARCHAR(255) PRIMARY KEY,
  event_id UUID NOT NULL REFERENCES events(id) ON DELETE CASCADE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_events_status ON events(status);
CREATE INDEX IF NOT EXISTS idx_events_partner_id ON events(partner_id);
CREATE INDEX IF NOT EXISTS idx_events_type ON events(type);
CREATE INDEX IF NOT EXISTS idx_events_created_at ON events(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_processing_history_event_id ON processing_history(event_id);
CREATE INDEX IF NOT EXISTS idx_idempotency_keys_expires_at ON idempotency_keys(expires_at);
`;

async function migrate(): Promise<void> {
  logger.info('Executando migrations...');
  await runDatabaseBootstrap();
  const pool = getPool();
  await pool.query(migrations);
  logger.info('Migrations executadas com sucesso');
  await pool.end();
}

migrate().catch((err) => {
  logger.error({ err }, 'Falha ao executar migrations');
  process.exit(1);
});
