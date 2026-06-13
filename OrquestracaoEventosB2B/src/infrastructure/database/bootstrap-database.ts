import pg from 'pg';
import { logger } from '../logging/logger.js';

export interface DatabaseBootstrapConfig {
  adminUrl: string;
  appUser: string;
  appPassword: string;
  databaseName: string;
}

function escapeSqlLiteral(value: string): string {
  return value.replace(/'/g, "''");
}

function assertSafeIdentifier(name: string, label: string): void {
  if (!/^[a-zA-Z_][a-zA-Z0-9_]*$/.test(name)) {
    throw new Error(`${label} inválido: ${name}`);
  }
}

async function withAdminPool<T>(
  adminUrl: string,
  database: string,
  fn: (pool: pg.Pool) => Promise<T>
): Promise<T> {
  const url = new URL(adminUrl);
  url.pathname = `/${database}`;
  const pool = new pg.Pool({
    connectionString: url.toString(),
    max: 1,
    connectionTimeoutMillis: 10_000,
  });
  try {
    return await fn(pool);
  } finally {
    await pool.end();
  }
}

/**
 * Cria banco, usuário da aplicação e permissões usando conexão admin (postgres).
 * Idempotente — seguro executar a cada migration ou startup da API.
 */
export async function bootstrapDatabase(config: DatabaseBootstrapConfig): Promise<void> {
  const { adminUrl, appUser, appPassword, databaseName } = config;

  assertSafeIdentifier(appUser, 'DB_APP_USER');
  assertSafeIdentifier(databaseName, 'DB_NAME');

  if (!appPassword) {
    throw new Error('DB_APP_PASSWORD não pode ser vazio');
  }

  logger.info(
    { database: databaseName, appUser },
    'Bootstrap PostgreSQL — verificando banco e usuário da aplicação'
  );

  await withAdminPool(adminUrl, 'postgres', async (admin) => {
    const { rows: userRows } = await admin.query<{ exists: number }>(
      'SELECT 1 AS exists FROM pg_roles WHERE rolname = $1',
      [appUser]
    );

    if (userRows.length === 0) {
      logger.info({ appUser }, 'Usuário não encontrado — criando');
      await admin.query(
        `CREATE ROLE "${appUser}" WITH LOGIN PASSWORD '${escapeSqlLiteral(appPassword)}'`
      );
    } else {
      logger.debug({ appUser }, 'Usuário já existe — atualizando senha');
      await admin.query(
        `ALTER ROLE "${appUser}" WITH LOGIN PASSWORD '${escapeSqlLiteral(appPassword)}'`
      );
    }

    const { rows: dbRows } = await admin.query<{ exists: number }>(
      'SELECT 1 AS exists FROM pg_database WHERE datname = $1',
      [databaseName]
    );

    if (dbRows.length === 0) {
      logger.info({ database: databaseName }, 'Banco não encontrado — criando');
      await admin.query(`CREATE DATABASE "${databaseName}" OWNER "${appUser}"`);
    } else {
      logger.debug({ database: databaseName }, 'Banco já existe — garantindo owner e grants');
      await admin.query(`ALTER DATABASE "${databaseName}" OWNER TO "${appUser}"`);
    }

    await admin.query(`GRANT ALL PRIVILEGES ON DATABASE "${databaseName}" TO "${appUser}"`);
  });

  await withAdminPool(adminUrl, databaseName, async (admin) => {
    await admin.query('CREATE EXTENSION IF NOT EXISTS "uuid-ossp"');
    await admin.query(`GRANT ALL ON SCHEMA public TO "${appUser}"`);
    await admin.query(`ALTER SCHEMA public OWNER TO "${appUser}"`);
    await admin.query(
      `ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO "${appUser}"`
    );
    await admin.query(
      `ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO "${appUser}"`
    );
  });

  logger.info(
    { database: databaseName, appUser },
    'Bootstrap PostgreSQL concluído'
  );
}

/** @deprecated Use bootstrapDatabase */
export async function ensureDatabaseExists(connectionString: string): Promise<void> {
  const url = new URL(connectionString);
  const databaseName = decodeURIComponent(url.pathname.replace(/^\//, ''));
  url.username = url.username || 'postgres';
  url.pathname = '/postgres';

  await bootstrapDatabase({
    adminUrl: url.toString(),
    appUser: url.username,
    appPassword: decodeURIComponent(url.password),
    databaseName,
  });
}
