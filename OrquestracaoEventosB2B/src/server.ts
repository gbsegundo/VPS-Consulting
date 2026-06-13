import { initTracing, shutdownTracing } from './infrastructure/tracing/index.js';

initTracing('orquestracao-eventos-api');

import { appConfig } from './config/index.js';
import { buildApp } from './app.js';
import { logger } from './infrastructure/logging/logger.js';
import { runDatabaseBootstrap } from './infrastructure/database/database-setup.js';
import { closePool } from './infrastructure/database/client.js';
import { closeRedis } from './infrastructure/redis/client.js';
import { closeQueues } from './infrastructure/queue/event.queue.js';

async function start(): Promise<void> {
  await runDatabaseBootstrap();

  const app = await buildApp();

  const shutdown = async (signal: string) => {
    logger.info({ signal }, 'Encerrando servidor...');
    await app.close();
    await closeQueues();
    await closePool();
    await closeRedis();
    await shutdownTracing();
    process.exit(0);
  };

  process.on('SIGTERM', () => shutdown('SIGTERM'));
  process.on('SIGINT', () => shutdown('SIGINT'));

  await app.listen({ port: appConfig.port, host: appConfig.host });
  logger.info(
    { port: appConfig.port, docs: `http://localhost:${appConfig.port}/docs` },
    'Servidor iniciado'
  );
}

start().catch((err) => {
  logger.error({ err }, 'Falha ao iniciar servidor');
  process.exit(1);
});
