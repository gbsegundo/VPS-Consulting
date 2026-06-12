# Diagnóstico Completo — Orquestração de Eventos B2B

Documento técnico e funcional descrevendo tudo o que foi implementado no microserviço, alinhado aos requisitos do desafio e às melhorias de produção aplicadas posteriormente.

**Versão:** 1.0.0  
**Stack:** Node.js 20 · TypeScript · Fastify · PostgreSQL · Redis · BullMQ

---

## Sumário

1. [Visão Geral](#1-visão-geral)
2. [Conformidade com o Desafio](#2-conformidade-com-o-desafio)
3. [Funcionalidades Implementadas](#3-funcionalidades-implementadas)
4. [Arquitetura Técnica](#4-arquitetura-técnica)
5. [Modelo de Dados](#5-modelo-de-dados)
6. [API REST e Documentação](#6-api-rest-e-documentação)
7. [Pipeline de Processamento](#7-pipeline-de-processamento)
8. [Alta Concorrência e Resiliência](#8-alta-concorrência-e-resiliência)
9. [Segurança e Proteções](#9-segurança-e-proteções)
10. [Observabilidade](#10-observabilidade)
11. [Infraestrutura e Deploy](#11-infraestrutura-e-deploy)
12. [Testes Automatizados](#12-testes-automatizados)
13. [Scripts NPM](#13-scripts-npm)
14. [Estrutura de Arquivos](#14-estrutura-de-arquivos)
15. [Limitações Conhecidas e Evoluções](#15-limitações-conhecidas-e-evoluções)

---

## 1. Visão Geral

O **OrquestracaoEventosB2B** é um microserviço que atua como orquestrador central de eventos entre parceiros comerciais B2B. Ele:

- **Recebe** eventos via API REST (resposta 202 Accepted)
- **Valida** formato e regras de negócio por tipo de evento
- **Enriquece** dados com metadados operacionais
- **Distribui** (simulado) para microserviços downstream via filas
- **Persiste** histórico completo de cada etapa
- **Gerencia** retry automático e dead-letter queue (DLQ)
- **Expõe** métricas, logs estruturados e tracing opcional

O processamento pesado ocorre de forma **assíncrona** em um worker separado, permitindo que a API responda rapidamente mesmo sob carga elevada.

---

## 2. Conformidade com o Desafio

| Requisito do desafio | Status | Implementação |
|---------------------|--------|---------------|
| Node.js + TypeScript | ✅ | Node 20, TS strict, ESM |
| Banco de dados (PostgreSQL ou MongoDB) | ✅ | PostgreSQL 16 com JSONB |
| Swagger / OpenAPI | ✅ | `@fastify/swagger` + UI em `/docs` |
| Docker + docker-compose | ✅ | Stack completa com um comando |
| Testes automatizados | ✅ | 30 testes Vitest |
| README detalhado | ✅ | [README.md](./README.md) |
| Alta concorrência | ✅ | API async + filas + worker paralelo |
| Rate limiting | ✅ | Redis distribuído multi-instância |
| Observabilidade (logs + métricas) | ✅ | Pino + Prometheus + OTEL opcional |
| Idempotência | ✅ | SET NX atômico + constraint DB |
| API REST de eventos | ✅ | 6 endpoints de negócio |
| Consulta de status | ✅ | `GET /api/v1/events/:id` + histórico |
| Reprocessamento | ✅ | `POST /api/v1/events/:id/reprocess` |
| Estatísticas | ✅ | `GET /api/v1/statistics` |
| Retry + dead-letter | ✅ | BullMQ 3 tentativas + DLQ |
| Reprocessamento manual DLQ | ✅ | Via endpoint reprocess |

---

## 3. Funcionalidades Implementadas

### 3.1 Recebimento de eventos

- Endpoint `POST /api/v1/events`
- Resposta **202 Accepted** — evento persistido e enfileirado
- Header opcional `Idempotency-Key` para deduplicação
- Header opcional `X-Partner-Id` para rate limit distribuído

### 3.2 Tipos de evento suportados

| Tipo | Regras de negócio no payload |
|------|------------------------------|
| `VENDA` | `orderId`, `amount` (> 0) |
| `DEVOLUCAO` | `orderId`, `reason` |
| `ATUALIZACAO_ESTOQUE` | `productId`, `quantity` |
| `PEDIDO_CRIADO` | `orderId` |
| `PEDIDO_CANCELADO` | `orderId` |
| `PAGAMENTO_CONFIRMADO` | `paymentId`, `amount` |

### 3.3 Consulta e listagem

- **Status individual** com histórico de processamento por etapa
- **Listagem paginada** com filtros: `status`, `type`, `partnerId`
- **Dead-letter queue** listável em `GET /api/v1/events/dead-letter`

### 3.4 Reprocessamento

- Manual via `POST /api/v1/events/:id/reprocess`
- Aceita eventos em `FAILED` ou `DEAD_LETTER`
- Reseta contador de retry e reenfileira no BullMQ

### 3.5 Estatísticas

- Totais por status, tipo e parceiro
- Contagem de dead-letter
- Tempo médio de processamento (eventos `COMPLETED`)
- Estado das filas (waiting, active, failed, completed)

### 3.6 Features extras

- **Priorização**: `PAGAMENTO_CONFIRMADO` e `PEDIDO_CANCELADO` = alta; `ATUALIZACAO_ESTOQUE` = baixa
- **Correlation ID**: `{partnerId}-{externalId}` para rastreabilidade
- **Simulação de downstream**: taxa de falha configurável (`DOWNSTREAM_FAILURE_RATE`)
- **Graceful shutdown**: SIGTERM/SIGINT encerram conexões ordenadamente

---

## 4. Arquitetura Técnica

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
                    │ Rate Limit   │     │  x10 jobs   │
                    │ Idempotência │     └──────┬──────┘
                    └──────────────┘            │
                           ┌────────────────────┼────────────────────┐
                           ▼                    ▼                    ▼
                    ┌─────────────┐     ┌─────────────┐     ┌─────────────┐
                    │  Validação  │────▶│Enriquecimento│───▶│ Distribuição│
                    └─────────────┘     └─────────────┘     └─────────────┘
```

### Decisões técnicas

| Camada | Tecnologia | Motivo |
|--------|-----------|--------|
| Runtime | Node.js 20 + TypeScript | I/O assíncrono, tipagem estática |
| HTTP | Fastify 5 | Performance superior, schema nativo |
| Persistência | PostgreSQL 16 | ACID, JSONB, constraints UNIQUE |
| Filas | BullMQ + Redis 7 | Retry exponencial, DLQ, alta throughput |
| Validação | Zod | Schemas type-safe composáveis |
| Logs | Pino | JSON estruturado, baixo overhead |
| Métricas | prom-client | Padrão Prometheus/Grafana |
| Tracing | OpenTelemetry | Instrumentação automática (opcional) |
| Rate limit | @fastify/rate-limit + Redis store | Compartilhado entre instâncias |
| Testes | Vitest + autocannon | Unit/integration + carga |

### Padrão arquitetural

Organização em camadas (Clean Architecture simplificada):

- **domain/** — entidades, enums, schemas, erros (sem dependências externas)
- **application/** — serviços de negócio (validação, enriquecimento, orquestração)
- **infrastructure/** — PostgreSQL, Redis, BullMQ, métricas, logs, tracing
- **presentation/** — rotas HTTP, schemas Swagger

---

## 5. Modelo de Dados

### Tabela `events`

| Coluna | Tipo | Descrição |
|--------|------|-----------|
| `id` | UUID PK | Identificador interno (pré-gerado na API) |
| `external_id` | VARCHAR(255) | ID do parceiro |
| `type` | VARCHAR(50) | Tipo do evento |
| `payload` | JSONB | Dados do evento |
| `partner_id` | VARCHAR(100) | Origem |
| `timestamp` | TIMESTAMPTZ | Data do evento |
| `status` | VARCHAR(30) | Estado do pipeline |
| `retry_count` | INTEGER | Tentativas realizadas |
| `enriched_data` | JSONB | Dados enriquecidos |
| `error_message` | TEXT | Último erro |
| `created_at` / `updated_at` | TIMESTAMPTZ | Auditoria |

**Constraint:** `UNIQUE (partner_id, external_id)`

### Tabela `processing_history`

Registra cada etapa: `VALIDATION`, `ENRICHMENT`, `DISTRIBUTION`, `REPROCESS` com status `STARTED`, `COMPLETED`, `FAILED` e metadata JSONB.

### Tabela `idempotency_keys`

| Coluna | Descrição |
|--------|-----------|
| `key` | PK — valor do header Idempotency-Key |
| `event_id` | FK para events |
| `expires_at` | TTL (default 24h) |

### Índices

- `events`: status, partner_id, type, created_at
- `processing_history`: event_id
- `idempotency_keys`: expires_at

---

## 6. API REST e Documentação

### Endpoints

| Método | Rota | Descrição | Status |
|--------|------|-----------|--------|
| POST | `/api/v1/events` | Receber evento | 202 |
| GET | `/api/v1/events/:id` | Status + histórico | 200 |
| GET | `/api/v1/events` | Listar (filtros + paginação) | 200 |
| POST | `/api/v1/events/:id/reprocess` | Reprocessar | 202 |
| GET | `/api/v1/events/dead-letter` | Listar DLQ | 200 |
| GET | `/api/v1/statistics` | Estatísticas | 200 |
| GET | `/health` | Health check | 200 |
| GET | `/metrics` | Prometheus | 200 |
| GET | `/docs` | Swagger UI | 200 |
| GET | `/docs/json` | OpenAPI JSON | 200 |
| GET | `/docs/yaml` | OpenAPI YAML | 200 |

### Documentação OpenAPI

- Schemas reutilizáveis registrados via `app.addSchema()` com `$id`
- Descrições por endpoint incluindo regras de payload por tipo
- Códigos de erro documentados: 400, 404, 409, 429, 500
- Enums de tipos e status de eventos

### Ciclo de status

```
RECEIVED → VALIDATING → ENRICHING → DISTRIBUTING → COMPLETED
                ↓              ↓              ↓
              FAILED ←──── FAILED ←──── FAILED
                ↓ (após N tentativas)
           DEAD_LETTER → REPROCESSING → ...
```

---

## 7. Pipeline de Processamento

### Fase 1 — API (síncrona, rápida)

1. Validação Zod + regras de negócio
2. Verificação de duplicata `(partnerId, externalId)`
3. Reserva idempotência (`SET NX` Redis) se header presente
4. Persistência do evento com UUID pré-gerado
5. Registro inicial no histórico
6. Enfileiramento BullMQ
7. Resposta 202

### Fase 2 — Worker (assíncrona)

1. **Validação** — regras de negócio por tipo
2. **Enriquecimento** — nome do parceiro, serviços downstream, prioridade, correlationId
3. **Distribuição** — simula envio para N serviços (latência + falha aleatória)
4. **Persistência** — cada etapa em `processing_history`

### Serviços downstream simulados por tipo

| Tipo | Serviços |
|------|----------|
| VENDA | billing, inventory, notification |
| DEVOLUCAO | billing, inventory, crm |
| ATUALIZACAO_ESTOQUE | inventory, catalog |
| PEDIDO_CRIADO | order, notification |
| PEDIDO_CANCELADO | order, billing, inventory |
| PAGAMENTO_CONFIRMADO | billing, order, notification |

---

## 8. Alta Concorrência e Resiliência

| Mecanismo | Configuração | Efeito |
|-----------|-------------|--------|
| Resposta 202 | Imediata após enqueue | API não bloqueia no pipeline |
| Worker BullMQ | `WORKER_CONCURRENCY=10` | 10 jobs paralelos |
| Pool PostgreSQL | `max: 20` conexões | Reuso sob carga |
| Filas Redis | BullMQ | Backpressure natural |
| API / Worker separados | docker-compose | Escala independente |
| Retry exponencial | 3 tentativas, 5s base | Recuperação de falhas transientes |
| Dead-letter queue | Após esgotar retries | Isolamento de eventos problemáticos |

---

## 9. Segurança e Proteções

### Idempotência (3 camadas)

1. **Redis SET NX** — reserva atômica da chave *antes* de persistir o evento
2. **PostgreSQL `idempotency_keys`** — persistência durável com TTL
3. **UNIQUE `(partner_id, external_id)`** — garantia no banco

Requisição duplicada retorna **409** `IDEMPOTENCY_CONFLICT` com referência ao evento existente. Em falha após reserva, a chave é liberada (`release`).

### Rate limiting distribuído

- Store **Redis** (`RedisRateLimitStore`) — contador compartilhado entre réplicas da API
- Chave: `X-Partner-Id` → `partnerId` no body → IP
- Default: 100 req/min por chave
- Resposta **429** `RATE_LIMIT_EXCEEDED`

### Validação de entrada

- Schema Zod na API
- Regras de negócio por tipo no `EventValidator`
- Timestamp não pode ser futuro
- Payload não pode ser vazio

---

## 10. Observabilidade

### Logs estruturados (Pino)

```json
{
  "level": "info",
  "time": "2024-06-15T12:00:00.000Z",
  "service": "orquestracao-eventos-b2b",
  "requestId": "abc-123",
  "eventId": "uuid",
  "msg": "Evento processado com sucesso"
}
```

- `requestId` por requisição (`x-request-id` ou UUID gerado)
- Child loggers com contexto (`partnerId`, `eventId`, `jobId`)
- JSON em produção; pretty-print em desenvolvimento

### Métricas Prometheus (`GET /metrics`)

| Métrica | Labels | Descrição |
|---------|--------|-----------|
| `events_received_total` | type, partner_id | Eventos recebidos |
| `events_processed_total` | status, type | Eventos processados |
| `events_processing_duration_seconds` | type | Histograma de latência |
| `events_retry_total` | type | Retries |
| `events_dead_letter_total` | type | DLQ |
| `http_requests_total` | method, route, status_code | HTTP |
| `http_request_duration_seconds` | method, route | Latência HTTP |
| Métricas Node.js default | — | CPU, memória, event loop |

### Tracing OpenTelemetry (opcional)

- Ativado com `OTEL_ENABLED=true`
- Serviços: `orquestracao-eventos-api`, `orquestracao-eventos-worker`
- Exportadores: OTLP (Jaeger) ou console
- Jaeger UI: `docker-compose --profile observability up -d jaeger` → http://localhost:16686

### Health check

`GET /health` verifica PostgreSQL e Redis → `healthy` ou `degraded`.

---

## 11. Infraestrutura e Deploy

### Docker Compose (`docker-compose up --build`)

| Serviço | Porta exposta | Descrição |
|---------|---------------|-----------|
| **api** | 3000 | REST API |
| postgres | — (rede interna) | Banco de dados |
| redis | — (rede interna) | Filas e cache |
| worker | — | Processador assíncrono |
| migrate | — | Migrations (one-shot) |
| jaeger | 4318, 16686 | Profile `observability` |

### Desenvolvimento local

`docker-compose.dev.yml` expõe PostgreSQL (5432) e Redis (6379) para dev local sem stack completa.

### Variáveis de ambiente principais

Ver [.env.example](./.env.example) — 20+ variáveis documentadas para DB, Redis, rate limit, retry, idempotência, worker, OTEL e load test.

---

## 12. Testes Automatizados

**Total: 30 testes** em 6 arquivos (Vitest)

| Arquivo | Escopo | Testes |
|---------|--------|--------|
| `event-validator.test.ts` | Regras de negócio por tipo | 8 |
| `event-enrichment.test.ts` | Enriquecimento e prioridade | 6 |
| `event-schema.test.ts` | Schemas Zod | 4 |
| `idempotency.store.test.ts` | SET NX atômico | 3 |
| `rate-limit.store.test.ts` | Key generator | 4 |
| `api.integration.test.ts` | Health, docs, metrics, erros | 5 |

### Teste de carga (`npm run test:load`)

- Ferramenta: **autocannon**
- Endpoint: `POST /api/v1/events`
- Critérios default: ≥15 RPS de sucesso, p99 ≤500ms, ≥90% taxa de sucesso
- Requer API saudável (`docker-compose up -d`)

---

## 13. Scripts NPM

| Script | Descrição |
|--------|-----------|
| `npm run build` | Compila TypeScript → `dist/` |
| `npm start` | Inicia API (produção) |
| `npm run dev` | API com hot-reload |
| `npm run worker` | Worker (produção) |
| `npm run worker:dev` | Worker com hot-reload |
| `npm test` | Testes unitários + integração |
| `npm run test:watch` | Testes em modo watch |
| `npm run test:coverage` | Cobertura de código |
| `npm run test:load` | Teste de carga |
| `npm run migrate` | Executa migrations |
| `npm run lint` | Verificação TypeScript |

---

## 14. Estrutura de Arquivos

```
OrquestracaoEventosB2B/
├── src/
│   ├── config/                    # Configurações centralizadas
│   ├── domain/
│   │   ├── entities/              # Event, ProcessingHistory
│   │   ├── enums/                 # EventType, EventStatus
│   │   ├── schemas/               # Zod schemas
│   │   └── errors/                # AppError, ValidationError, etc.
│   ├── application/services/
│   │   ├── event.service.ts       # Orquestração principal
│   │   ├── event-validator.service.ts
│   │   └── event-enrichment.service.ts
│   ├── infrastructure/
│   │   ├── database/              # Pool PG, repository, migrate
│   │   ├── redis/                 # Client, idempotency, rate-limit store
│   │   ├── queue/                 # BullMQ queues e worker factory
│   │   ├── logging/               # Pino logger
│   │   ├── metrics/               # Prometheus
│   │   └── tracing/               # OpenTelemetry
│   ├── presentation/
│   │   ├── routes/                # Rotas REST + error handler
│   │   └── swagger/               # Schemas OpenAPI reutilizáveis
│   ├── app.ts                     # Bootstrap Fastify
│   ├── server.ts                  # Entry point API
│   └── worker.ts                  # Entry point Worker
├── tests/                         # 6 arquivos, 30 testes
├── scripts/load-test.ts           # Teste de carga autocannon
├── docker-compose.yml             # Stack produção
├── docker-compose.dev.yml         # PG + Redis para dev local
├── Dockerfile                     # Multi-stage build
├── .env.example
├── README.md
└── DIAGNOSTICO.md                 # Este documento
```

---

## 15. Limitações Conhecidas e Evoluções

| Limitação | Impacto | Evolução sugerida |
|-----------|---------|-------------------|
| Pool PostgreSQL (max 20) | Degradação sob carga extrema (>1000 req/s) | Aumentar pool ou PgBouncer |
| 1 réplica API/Worker no compose | Sem HA nativo | Kubernetes + HPA |
| Downstream simulado | Não integra serviços reais | Adapters HTTP/gRPC reais |
| OTEL desabilitado por default | Tracing requer config manual | Habilitar no compose |
| Autenticação ausente | API aberta | JWT/API Key por parceiro |
| Teste de carga local | Depende de hardware/docker | Pipeline CI com thresholds |

---

## Conclusão

O projeto atende **integralmente** aos requisitos funcionais e técnicos do desafio B2B, com melhorias adicionais de produção:

- Rate limit **distribuído** via Redis
- Idempotência **atômica** com SET NX
- Tracing **OpenTelemetry** com Jaeger
- **Testes de carga** automatizados

A arquitetura assíncrona (API + Worker + Filas) posiciona o serviço para processar milhares de eventos concorrentes, com observabilidade completa e mecanismos de resiliência (retry, DLQ, reprocessamento manual).

---

*Documento gerado em junho/2024 — alinhado ao estado atual do repositório.*
