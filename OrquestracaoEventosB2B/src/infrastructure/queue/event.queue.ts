import { Queue, Worker, Job } from 'bullmq';
import { appConfig } from '../../config/index.js';
import { logger } from '../logging/logger.js';

const QUEUE_NAME = 'event-processing';
const DLQ_NAME = 'event-dead-letter';

function getConnectionOptions() {
  const url = new URL(appConfig.redisUrl);
  return {
    host: url.hostname,
    port: parseInt(url.port || '6379', 10),
    password: url.password || undefined,
  };
}

export interface EventJobData {
  eventId: string;
  attempt: number;
  isReprocess?: boolean;
}

let processingQueue: Queue<EventJobData> | null = null;
let deadLetterQueue: Queue<EventJobData> | null = null;

export function getProcessingQueue(): Queue<EventJobData> {
  if (!processingQueue) {
    processingQueue = new Queue<EventJobData>(QUEUE_NAME, {
      connection: getConnectionOptions(),
      defaultJobOptions: {
        attempts: appConfig.retry.maxAttempts,
        backoff: {
          type: 'exponential',
          delay: appConfig.retry.backoffMs,
        },
        removeOnComplete: { count: 1000 },
        removeOnFail: false,
      },
    });
  }
  return processingQueue;
}

export function getDeadLetterQueue(): Queue<EventJobData> {
  if (!deadLetterQueue) {
    deadLetterQueue = new Queue<EventJobData>(DLQ_NAME, {
      connection: getConnectionOptions(),
      defaultJobOptions: {
        removeOnComplete: false,
        removeOnFail: false,
      },
    });
  }
  return deadLetterQueue;
}

export async function enqueueEvent(
  eventId: string,
  options?: { delay?: number; isReprocess?: boolean }
): Promise<void> {
  const queue = getProcessingQueue();
  await queue.add(
    'process-event',
    { eventId, attempt: 1, isReprocess: options?.isReprocess },
    { delay: options?.delay }
  );
  logger.debug({ eventId }, 'Evento enfileirado para processamento');
}

export async function moveToDeadLetter(eventId: string, attempt: number): Promise<void> {
  const dlq = getDeadLetterQueue();
  await dlq.add('dead-letter', { eventId, attempt });
  logger.warn({ eventId, attempt }, 'Evento movido para dead-letter queue');
}

export async function reprocessFromDeadLetter(eventId: string): Promise<void> {
  const dlq = getDeadLetterQueue();
  const jobs = await dlq.getJobs(['waiting', 'delayed', 'paused']);
  for (const job of jobs) {
    if (job.data.eventId === eventId) {
      await job.remove();
      break;
    }
  }
  await enqueueEvent(eventId, { isReprocess: true });
}

export function createEventWorker(
  processor: (job: Job<EventJobData>) => Promise<void>
): Worker<EventJobData> {
  const worker = new Worker<EventJobData>(QUEUE_NAME, processor, {
    connection: getConnectionOptions(),
    concurrency: appConfig.workerConcurrency,
  });

  worker.on('completed', (job) => {
    logger.info({ eventId: job.data.eventId, jobId: job.id }, 'Job processado com sucesso');
  });

  worker.on('failed', (job, err) => {
    logger.error(
      { eventId: job?.data.eventId, jobId: job?.id, err, attemptsMade: job?.attemptsMade },
      'Job falhou'
    );
  });

  worker.on('error', (err) => {
    logger.error({ err }, 'Erro no worker');
  });

  return worker;
}

export async function closeQueues(): Promise<void> {
  const closePromises: Promise<void>[] = [];
  if (processingQueue) closePromises.push(processingQueue.close());
  if (deadLetterQueue) closePromises.push(deadLetterQueue.close());
  await Promise.all(closePromises);
  processingQueue = null;
  deadLetterQueue = null;
}

export async function getQueueStats(): Promise<{
  processing: { waiting: number; active: number; failed: number; completed: number };
  deadLetter: { waiting: number };
}> {
  const [processingCounts, dlqCounts] = await Promise.all([
    getProcessingQueue().getJobCounts('waiting', 'active', 'failed', 'completed'),
    getDeadLetterQueue().getJobCounts('waiting'),
  ]);

  return {
    processing: {
      waiting: processingCounts.waiting ?? 0,
      active: processingCounts.active ?? 0,
      failed: processingCounts.failed ?? 0,
      completed: processingCounts.completed ?? 0,
    },
    deadLetter: {
      waiting: dlqCounts.waiting ?? 0,
    },
  };
}
