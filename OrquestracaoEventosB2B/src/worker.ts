import { initTracing, shutdownTracing } from './infrastructure/tracing/index.js';

initTracing('orquestracao-eventos-worker');

import { appConfig } from './config/index.js';
import { eventService } from './application/services/event.service.js';
import { createEventWorker } from './infrastructure/queue/event.queue.js';
import { logger } from './infrastructure/logging/logger.js';
import { closePool } from './infrastructure/database/client.js';
import { closeRedis } from './infrastructure/redis/client.js';
import { closeQueues } from './infrastructure/queue/event.queue.js';

async function startWorker(): Promise<void> {
  logger.info(
    { concurrency: appConfig.workerConcurrency },
    'Iniciando worker de processamento de eventos'
  );

  const worker = createEventWorker(async (job) => {
    await eventService.processEventJob(job);
  });

  const shutdown = async (signal: string) => {
    logger.info({ signal }, 'Encerrando worker...');
    await worker.close();
    await closeQueues();
    await closePool();
    await closeRedis();
    await shutdownTracing();
    process.exit(0);
  };

  process.on('SIGTERM', () => shutdown('SIGTERM'));
  process.on('SIGINT', () => shutdown('SIGINT'));

  logger.info('Worker pronto para processar eventos');
}

startWorker().catch((err) => {
  logger.error({ err }, 'Falha ao iniciar worker');
  process.exit(1);
});
