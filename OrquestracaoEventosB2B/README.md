# Orquestração de Eventos B2B

Microserviço de orquestração de eventos para plataforma B2B. Recebe eventos de parceiros comerciais, valida, enriquece, distribui para serviços downstream e gerencia retry/dead-letter com alta concorrência.

> **Diagnóstico completo:** consulte [DIAGNOSTICO.md](./DIAGNOSTICO.md) para a análise detalhada de funcionalidades, conformidade com o desafio, arquitetura técnica, testes e limitações.

## Sumário

- [Diagnóstico Completo](./DIAGNOSTICO.md)
- [Arquitetura](#arquitetura)
- [Decisões Técnicas](#decisões-técnicas)
- [Pré-requisitos](#pré-requisitos)
- [Execução Rápida (Docker)](#execução-rápida-docker)
- [Desenvolvimento Local](#desenvolvimento-local)
- [API REST](#api-rest)
- [Fluxo de Processamento](#fluxo-de-processamento)
- [Idempotência](#idempotência)
- [Retry e Dead-Letter](#retry-e-dead-letter)
- [Observabilidade](#observabilidade)
- [Testes](#testes)
- [Scripts NPM](#scripts-npm)
- [Variáveis de Ambiente](#variáveis-de-ambiente)

---

## Arquitetura

```
┌─────────────┐     ┌──────────────┐     ┌─────────────┐
│  Parceiros  │────▶│   API REST   │────▶│  PostgreSQL │
│   (B2B)     │     │  (Fastify)   │     │  (Eventos)  │
└─────────────┘     └──────┬───────┘     └─────────────┘
                           │
                           ▼
                    ┌──────────────┐     ┌─────────────┐
                    │    Redis     │◀───▶│   Worker    │
                    │ Filas/Cache  │     │  (BullMQ)   │
                    │ Rate Limit   │     └──────┬──────┘
                    │ Idempotência │            │
                    └──────────────┘     ┌──────┴──────┐
                                         ▼      ▼      ▼
                                   Validação → Enriquecimento → Distribuição
```

### Estrutura do Projeto

```
src/
├── config/              # Configurações centralizadas
├── domain/              # Entidades, enums, schemas, erros
├── application/         # Serviços de negócio
├── infrastructure/      # DB, Redis, filas, métricas, logs, tracing
├── presentation/        # Rotas HTTP + schemas Swagger
├── app.ts               # Bootstrap Fastify
├── server.ts            # Entry point da API
└── worker.ts            # Entry point do worker
scripts/                 # Teste de carga (autocannon)
tests/                   # 30 testes automatizados (Vitest)
```

---

## Decisões Técnicas

| Decisão | Escolha | Justificativa |
|---------|---------|---------------|
| **Runtime** | Node.js 20 + TypeScript | Tipagem estática, ecossistema maduro, alta concorrência I/O |
| **Framework HTTP** | Fastify 5 | ~2x mais rápido que Express, schema validation nativo |
| **Banco de Dados** | PostgreSQL 16 | ACID, JSONB, constraints UNIQUE para idempotência |
| **Filas** | BullMQ + Redis 7 | Retry exponencial, dead-letter, alta throughput |
| **Validação** | Zod | Type-safe, composável, mensagens claras |
| **Logs** | Pino | JSON estruturado, baixo overhead |
| **Métricas** | Prometheus (prom-client) | Padrão Grafana/K8s |
| **Tracing** | OpenTelemetry | Instrumentação automática (opcional) |
| **Rate Limiting** | @fastify/rate-limit + Redis store | Distribuído multi-instância |
| **Documentação** | Swagger/OpenAPI 3.1 | `/docs`, `/docs/json`, `/docs/yaml` |

### Alta Concorrência

- API assíncrona: persiste, enfileira e responde **202 Accepted**
- Worker separado com concorrência configurável (default: 10 jobs)
- Pool PostgreSQL (max: 20 conexões)
- Processamento desacoplado via filas Redis

### Segurança

- Rate limiting distribuído por parceiro/IP (Redis)
- Validação schema + regras de negócio por tipo
- Idempotência atômica (`SET NX`) via header `Idempotency-Key`
- Constraint UNIQUE `(partner_id, external_id)` no banco

---

## Pré-requisitos

- **Docker** e **Docker Compose** (recomendado)
- Ou localmente: Node.js 20+, PostgreSQL 16, Redis 7

---

## Execução Rápida (Docker)

Um único comando sobe toda a stack:

```bash
docker-compose up --build
```

Serviços iniciados:

| Serviço | Porta | Descrição |
|---------|-------|-----------|
| **api** | **3000** | REST API + Swagger (única porta exposta) |
| postgres | rede interna | Persistência |
| redis | rede interna | Filas, cache, rate limit, idempotência |
| worker | — | Processamento assíncrono |
| migrate | — | Migrations (executa uma vez) |
| jaeger | 4318, 16686 | Profile `observability` (opcional) |

### Verificar saúde

```bash
curl http://localhost:3000/health
```

### Documentação Swagger / OpenAPI

| Recurso | URL |
|---------|-----|
| **Swagger UI** (interativo) | http://localhost:3000/docs |
| **OpenAPI JSON** | http://localhost:3000/docs/json |
| **OpenAPI YAML** | http://localhost:3000/docs/yaml |

### Enviar um evento de teste

```bash
curl -X POST http://localhost:3000/api/v1/events \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: test-key-001" \
  -d '{
    "externalId": "ORD-2024-001",
    "type": "VENDA",
    "payload": {
      "orderId": "ORD-2024-001",
      "amount": 299.90,
      "items": [{"sku": "PROD-001", "qty": 2}]
    },
    "partnerId": "partner-001"
  }'
```

Resposta esperada (202):

```json
{
  "id": "uuid-gerado",
  "externalId": "ORD-2024-001",
  "type": "VENDA",
  "status": "RECEIVED",
  "message": "Evento recebido e enfileirado para processamento"
}
```

### Consultar status e estatísticas

```bash
curl http://localhost:3000/api/v1/events/{id}
curl http://localhost:3000/api/v1/statistics
```

---

## Desenvolvimento Local

```bash
# 1. Instalar dependências
npm install

# 2. Copiar variáveis de ambiente
cp .env.example .env

# 3. Subir PostgreSQL e Redis (portas 5432/6379 expostas)
docker-compose -f docker-compose.dev.yml up -d

# 4. Executar migrations
npm run build && npm run migrate

# 5. Iniciar API (terminal 1)
npm run dev

# 6. Iniciar Worker (terminal 2)
npm run worker:dev
```

---

## API REST

| Método | Endpoint | Descrição |
|--------|----------|-----------|
| `POST` | `/api/v1/events` | Receber evento de parceiro |
| `GET` | `/api/v1/events/:id` | Consultar status e histórico |
| `GET` | `/api/v1/events` | Listar eventos (filtros: status, type, partnerId) |
| `POST` | `/api/v1/events/:id/reprocess` | Reprocessar evento com falha |
| `GET` | `/api/v1/events/dead-letter` | Listar eventos na dead-letter |
| `GET` | `/api/v1/statistics` | Estatísticas de processamento |
| `GET` | `/health` | Health check |
| `GET` | `/metrics` | Métricas Prometheus |
| `GET` | `/docs` | Documentação Swagger |

### Tipos de Evento

| Tipo | Campos obrigatórios no payload |
|------|-------------------------------|
| `VENDA` | `orderId`, `amount` (> 0) |
| `DEVOLUCAO` | `orderId`, `reason` |
| `ATUALIZACAO_ESTOQUE` | `productId`, `quantity` |
| `PEDIDO_CRIADO` | `orderId` |
| `PEDIDO_CANCELADO` | `orderId` |
| `PAGAMENTO_CONFIRMADO` | `paymentId`, `amount` |

### Status de Processamento

```
RECEIVED → VALIDATING → ENRICHING → DISTRIBUTING → COMPLETED
                ↓              ↓              ↓
              FAILED ←──── FAILED ←──── FAILED
                ↓ (após N tentativas)
           DEAD_LETTER → REPROCESSING → ...
```

---

## Fluxo de Processamento

1. **Recebimento**: valida schema, reserva idempotência (SET NX), persiste evento
2. **Enfileiramento**: evento adicionado à fila BullMQ (Redis)
3. **Validação**: worker valida regras de negócio por tipo
4. **Enriquecimento**: nome do parceiro, serviços downstream, prioridade, correlationId
5. **Distribuição**: simula envio para microserviços (taxa de falha configurável)
6. **Persistência**: cada etapa registrada em `processing_history`

---

## Idempotência

Três camadas de proteção contra duplicatas:

1. **Redis SET NX** — reserva atômica da chave *antes* de persistir o evento
2. **PostgreSQL `idempotency_keys`** — persistência durável (TTL 24h)
3. **Constraint `(partner_id, external_id)`** — garantia no banco

Reenvio com mesma `Idempotency-Key` retorna **409 Conflict** com referência ao evento existente.

---

## Retry e Dead-Letter

- **Retry automático**: até 3 tentativas com backoff exponencial (5s base)
- **Dead-Letter Queue**: após esgotar tentativas, evento vai para DLQ
- **Reprocessamento manual**: `POST /api/v1/events/:id/reprocess`

```
MAX_RETRY_ATTEMPTS=3
RETRY_BACKOFF_MS=5000
DOWNSTREAM_FAILURE_RATE=0.1
```

---

## Observabilidade

### Logs Estruturados (Pino)

JSON com `service`, `requestId`, `eventId`, `partnerId` e timestamps ISO 8601.

### Métricas Prometheus (`/metrics`)

- `events_received_total`, `events_processed_total`, `events_processing_duration_seconds`
- `events_retry_total`, `events_dead_letter_total`
- `http_requests_total`, `http_request_duration_seconds`

### Tracing OpenTelemetry

```bash
docker-compose --profile observability up -d jaeger   # UI: http://localhost:16686
OTEL_ENABLED=true npm run dev
```

| Variável | Default | Descrição |
|----------|---------|-----------|
| `OTEL_ENABLED` | `false` | Ativa tracing |
| `OTEL_EXPORTER` | `otlp` | `otlp` ou `console` |
| `OTEL_EXPORTER_OTLP_ENDPOINT` | `http://localhost:4318/v1/traces` | Coletor OTLP |

### Rate Limiting Distribuído (Redis)

Store Redis compartilhado entre instâncias da API. Chave por `X-Partner-Id` → `partnerId` → IP. Resposta **429**.

---

## Testes

```bash
npm test              # 30 testes (unit + integração)
npm run test:watch
npm run test:coverage
npm run test:load     # teste de carga (API deve estar rodando)
```

### Teste de carga

```bash
docker-compose up -d
npm run test:load
```

| Variável | Default | Descrição |
|----------|---------|-----------|
| `LOAD_TEST_URL` | `http://localhost:3000` | URL base |
| `LOAD_TEST_CONNECTIONS` | `10` | Conexões simultâneas |
| `LOAD_TEST_DURATION` | `10` | Duração (segundos) |
| `LOAD_TEST_MIN_RPS` | `15` | RPS mínimo de sucesso (2xx) |
| `LOAD_TEST_MAX_P99_MS` | `500` | Latência p99 máxima (ms) |
| `LOAD_TEST_MIN_SUCCESS_RATE` | `0.90` | Taxa mínima de sucesso (90%) |

Cobertura: validação, enriquecimento, schemas Zod, idempotência SET NX, rate limit, integração API.

---

## Scripts NPM

| Script | Descrição |
|--------|-----------|
| `npm run build` | Compila TypeScript |
| `npm start` | API (produção) |
| `npm run dev` | API com hot-reload |
| `npm run worker` | Worker (produção) |
| `npm run worker:dev` | Worker com hot-reload |
| `npm test` | Testes automatizados |
| `npm run test:load` | Teste de carga |
| `npm run migrate` | Executa migrations |
| `npm run lint` | Verificação TypeScript |

---

## Variáveis de Ambiente

| Variável | Default | Descrição |
|----------|---------|-----------|
| `PORT` | 3000 | Porta da API |
| `DATABASE_URL` | — | Connection string PostgreSQL |
| `REDIS_URL` | — | Connection string Redis |
| `RATE_LIMIT_MAX` | 100 | Máx. requisições por janela |
| `RATE_LIMIT_WINDOW_MS` | 60000 | Janela do rate limit (ms) |
| `MAX_RETRY_ATTEMPTS` | 3 | Tentativas antes de DLQ |
| `RETRY_BACKOFF_MS` | 5000 | Backoff base para retry |
| `IDEMPOTENCY_TTL_SECONDS` | 86400 | TTL da chave de idempotência |
| `WORKER_CONCURRENCY` | 10 | Jobs simultâneos no worker |
| `DOWNSTREAM_FAILURE_RATE` | 0.1 | Taxa de falha simulada (0–1) |
| `OTEL_ENABLED` | `false` | Tracing OpenTelemetry |
| `OTEL_EXPORTER` | `otlp` | `otlp` ou `console` |
| `OTEL_EXPORTER_OTLP_ENDPOINT` | `http://localhost:4318/v1/traces` | Endpoint OTLP |
| `LOAD_TEST_*` | — | Configuração do teste de carga |

Consulte [.env.example](./.env.example) para a lista completa.

---

## Documentação Adicional

- **[DIAGNOSTICO.md](./DIAGNOSTICO.md)** — diagnóstico completo: conformidade, funcionalidades, arquitetura, testes e limitações

---

## Licença

MIT
