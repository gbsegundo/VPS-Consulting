/**
 * Teste de carga — valida throughput da API de recebimento de eventos.
 *
 * Uso:
 *   npm run build && npm run test:load
 *   LOAD_TEST_URL=http://localhost:3000 npm run test:load
 *
 * Variáveis:
 *   LOAD_TEST_URL          — base URL (default: http://localhost:3000)
 *   LOAD_TEST_CONNECTIONS  — conexões simultâneas (default: 50)
 *   LOAD_TEST_DURATION     — duração em segundos (default: 15)
 *   LOAD_TEST_MIN_RPS      — RPS mínimo esperado (default: 30)
 *   LOAD_TEST_MAX_P99_MS   — latência p99 máxima em ms (default: 2000)
 */

import autocannon from 'autocannon';

const baseUrl = process.env.LOAD_TEST_URL ?? 'http://localhost:3000';
const connections = parseInt(process.env.LOAD_TEST_CONNECTIONS ?? '10', 10);
const duration = parseInt(process.env.LOAD_TEST_DURATION ?? '10', 10);
const minRps = parseFloat(process.env.LOAD_TEST_MIN_RPS ?? '15');
const maxP99Ms = parseFloat(process.env.LOAD_TEST_MAX_P99_MS ?? '500');
const minSuccessRate = parseFloat(process.env.LOAD_TEST_MIN_SUCCESS_RATE ?? '0.90');

function buildPayload(index: number) {
  return JSON.stringify({
    externalId: `LOAD-${Date.now()}-${index}`,
    type: 'VENDA',
    payload: { orderId: `ORD-LOAD-${index}`, amount: 99.9 },
    partnerId: 'partner-load-test',
  });
}

async function healthCheck(): Promise<boolean> {
  try {
    const res = await fetch(`${baseUrl}/health`);
    return res.ok;
  } catch {
    return false;
  }
}

async function runLoadTest(): Promise<void> {
  console.log('\n=== Teste de Carga — Orquestração Eventos B2B ===\n');
  console.log(`URL:         ${baseUrl}`);
  console.log(`Conexões:    ${connections}`);
  console.log(`Duração:     ${duration}s`);
  console.log(`Min RPS:     ${minRps}`);
  console.log(`Max p99:     ${maxP99Ms}ms\n`);

  const healthy = await healthCheck();
  if (!healthy) {
    console.error(`API indisponível em ${baseUrl}/health`);
    console.error('Execute: docker-compose up -d  ou  npm run dev');
    process.exit(1);
  }

  let counter = 0;

  const result = await autocannon({
    url: `${baseUrl}/api/v1/events`,
    connections,
    duration,
    pipelining: 1,
    headers: {
      'content-type': 'application/json',
      'x-partner-id': 'partner-load-test',
    },
    requests: [
      {
        method: 'POST',
        setupRequest: (reqData) => {
          const i = counter++;
          reqData.headers = reqData.headers ?? {};
          reqData.headers['x-partner-id'] = `partner-load-${i % 100}`;
          reqData.body = Buffer.from(buildPayload(i));
          return reqData;
        },
      },
    ],
  });

  autocannon.printResult(result, { renderProgressBar: false, renderResultsTable: true });

  const totalRequests = result.requests.total;
  const successCodes = result['2xx'] ?? 0;
  const rateLimited = result['429'] ?? 0;
  const serverErrors = result['5xx'] ?? 0;
  const clientErrors = (result['4xx'] ?? 0) - rateLimited;
  const transportErrors = result.errors + result.timeouts;
  const successRps = successCodes / duration;
  const p99 = result.latency.p99;
  const successRate = totalRequests > 0 ? successCodes / totalRequests : 0;

  console.log('\n--- Análise ---');
  console.log(`Total requests: ${totalRequests}`);
  console.log(`Throughput:     ${result.requests.average.toFixed(1)} req/s (bruto)`);
  console.log(`Sucesso (2xx):    ${successCodes} (${(successRate * 100).toFixed(1)}%) — ${successRps.toFixed(1)} req/s`);
  console.log(`Latência p99:   ${p99} ms`);
  console.log(`Rate limited:   ${rateLimited}`);
  console.log(`4xx (exc. 429): ${clientErrors}`);
  console.log(`5xx:            ${serverErrors}`);
  console.log(`Transport err:  ${transportErrors}`);

  const failures: string[] = [];

  if (successRps < minRps) {
    failures.push(`RPS de sucesso ${successRps.toFixed(1)} abaixo do mínimo ${minRps}`);
  }
  if (p99 > maxP99Ms) {
    failures.push(`p99 ${p99}ms acima do máximo ${maxP99Ms}ms`);
  }
  if (successRate < minSuccessRate) {
    failures.push(
      `Taxa de sucesso ${(successRate * 100).toFixed(1)}% abaixo do mínimo ${(minSuccessRate * 100).toFixed(0)}%`
    );
  }

  if (failures.length > 0) {
    console.error('\nFALHOU:');
    failures.forEach((f) => console.error(`  - ${f}`));
    process.exit(1);
  }

  console.log('\nPASSOU — throughput dentro dos limites configurados.\n');
}

runLoadTest().catch((err) => {
  console.error('Erro no teste de carga:', err);
  process.exit(1);
});
