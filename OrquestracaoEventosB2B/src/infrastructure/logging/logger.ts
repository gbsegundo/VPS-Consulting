import pino from 'pino';
import { appConfig } from '../../config/index.js';

export const logger = pino({
  level: appConfig.isProduction ? 'info' : 'debug',
  transport: appConfig.isProduction
    ? undefined
    : {
        target: 'pino-pretty',
        options: {
          colorize: true,
          translateTime: 'SYS:standard',
          ignore: 'pid,hostname',
        },
      },
  base: {
    service: 'orquestracao-eventos-b2b',
    env: appConfig.nodeEnv,
  },
  formatters: {
    level(label) {
      return { level: label };
    },
  },
  timestamp: pino.stdTimeFunctions.isoTime,
});

export function createChildLogger(context: Record<string, unknown>) {
  return logger.child(context);
}
