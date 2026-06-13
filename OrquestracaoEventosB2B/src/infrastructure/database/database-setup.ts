import { bootstrapDatabase } from './bootstrap-database.js';
import { appConfig } from '../../config/index.js';

export async function runDatabaseBootstrap(): Promise<void> {
  await bootstrapDatabase({
    adminUrl: appConfig.databaseAdminUrl,
    appUser: appConfig.databaseAppUser,
    appPassword: appConfig.databaseAppPassword,
    databaseName: appConfig.databaseName,
  });
}
