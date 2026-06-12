# Diagnóstico Completo — Gestão de Créditos para Parceiros

> **Versão:** 1.0.0  
> **Organização:** VPS Consulting  
> **Stack:** Kotlin 1.9 · Spring Boot 3.3 · PostgreSQL · Redis · RabbitMQ  
> **Última atualização:** Junho/2026

---

## Sumário

1. [Visão Geral](#1-visão-geral)
2. [Objetivo de Negócio](#2-objetivo-de-negócio)
3. [Stack Tecnológica](#3-stack-tecnológica)
4. [Arquitetura do Sistema](#4-arquitetura-do-sistema)
5. [Estrutura do Projeto](#5-estrutura-do-projeto)
6. [Modelo de Dados](#6-modelo-de-dados)
7. [Funcionalidades Implementadas](#7-funcionalidades-implementadas)
8. [Fluxos de Processamento](#8-fluxos-de-processamento)
9. [Idempotência](#9-idempotência)
10. [Controle de Concorrência](#10-controle-de-concorrência)
11. [Cache com Redis](#11-cache-com-redis)
12. [Conciliação de Transações](#12-conciliação-de-transações)
13. [Notificações Assíncronas (RabbitMQ)](#13-notificações-assíncronas-rabbitmq)
14. [Autenticação e Segurança (JWT)](#14-autenticação-e-segurança-jwt)
15. [Métricas e Observabilidade](#15-métricas-e-observabilidade)
16. [Tratamento de Erros](#16-tratamento-de-erros)
17. [Logs Estruturados](#17-logs-estruturados)
18. [Configuração da Aplicação](#18-configuração-da-aplicação)
19. [Infraestrutura e Deploy](#19-infraestrutura-e-deploy)
20. [Documentação da API (OpenAPI/Swagger)](#20-documentação-da-api-openapiswagger)
21. [Estratégia de Testes](#21-estratégia-de-testes)
22. [Cobertura de Código (JaCoCo)](#22-cobertura-de-código-jacoco)
23. [Pontos de Atenção e Limitações](#23-pontos-de-atenção-e-limitações)
24. [Referência Rápida de Endpoints](#24-referência-rápida-de-endpoints)
25. [Atendimento aos Requisitos do Desafio](#25-atendimento-aos-requisitos-do-desafio)

---

## 1. Visão Geral

O **Gestão de Créditos para Parceiros** é um microserviço REST B2B responsável por gerenciar saldos de crédito de parceiros comerciais. O sistema foi projetado para operar em ambientes de **alta concorrência**, garantindo:

- **Consistência financeira** (saldo nunca negativo, transações ACID)
- **Idempotência** em todas as operações mutáveis
- **Resiliência** via retry, conciliação agendada e mensageria assíncrona
- **Observabilidade** com logs JSON, métricas Micrometer/Prometheus e health checks
- **Segurança** stateless com JWT (client credentials)

O serviço expõe uma API versionada (`/api/v1/`) consumida por sistemas parceiros que precisam creditar, debitar e consultar saldos de forma confiável.

---

## 2. Objetivo de Negócio

Parceiros B2B acumulam créditos (bônus, compensações, pré-pagamentos) e consomem esses créditos ao reportar vendas ou utilizar benefícios. O microserviço centraliza essa gestão, substituindo processos manuais ou planilhas por uma API confiável.

### Capacidades de negócio entregues

| Capacidade | Descrição |
|---|---|
| Consulta de saldo | Retorna saldo atual e timestamp da última atualização |
| Crédito | Adiciona valor à conta do parceiro |
| Débito | Consome créditos com validação de saldo |
| Histórico | Lista transações paginadas por parceiro |
| Idempotência | Evita duplicação em retentativas de rede |
| Conciliação | Recupera transações que ficaram pendentes |
| Notificação | Alerta sistemas externos sobre transações de alto valor |
| Autenticação | Protege a API com JWT Bearer |

### Atores

- **Cliente API (parceiro):** sistema externo que consome a REST API com credenciais JWT
- **Sistema de notificação (simulado):** consumer RabbitMQ que reage a transações ≥ R$ 1.000,00
- **Operações/DevOps:** monitoram health, métricas e logs via Actuator/Prometheus

---

## 3. Stack Tecnológica

### Linguagem e runtime

| Tecnologia | Versão | Uso |
|---|---|---|
| Kotlin | 1.9.25 | Linguagem principal |
| Java | 17 | JVM target |
| Spring Boot | 3.3.5 | Framework base |
| Gradle | 8.x | Build e dependências |

### Dependências principais

| Biblioteca | Finalidade |
|---|---|
| `spring-boot-starter-web` | REST API (Tomcat embutido) |
| `spring-boot-starter-data-jpa` | Persistência ORM (Hibernate) |
| `spring-boot-starter-validation` | Bean Validation (`@Valid`, `@DecimalMin`) |
| `spring-boot-starter-security` | Segurança HTTP |
| `spring-boot-starter-cache` + `data-redis` | Cache distribuído |
| `spring-boot-starter-amqp` | Integração RabbitMQ |
| `spring-boot-starter-actuator` | Health, métricas, Prometheus |
| `spring-retry` + `spring-aspects` | Retry em conflitos de concorrência |
| `flyway-core` | Migrations de banco |
| `postgresql` | Driver JDBC produção |
| `jjwt` 0.12.6 | Geração/validação JWT (HS256) |
| `springdoc-openapi` 2.6.0 | Swagger UI / OpenAPI 3 |
| `micrometer-registry-prometheus` | Exportação métricas Prometheus |
| `logstash-logback-encoder` 8.0 | Logs JSON estruturados |

### Infraestrutura (Docker Compose)

| Serviço | Imagem | Porta | Função |
|---|---|---|---|
| PostgreSQL | `postgres:16-alpine` | 5432 | Banco principal (ACID) |
| Redis | `redis:7-alpine` | 6379 | Cache de saldo |
| RabbitMQ | `rabbitmq:3.13-management-alpine` | 5672 / 15672 | Mensageria + UI admin |
| App | Build local (`Dockerfile`) | 8080 (configurável via `APP_PORT`) | Microserviço |

---

## 4. Arquitetura do Sistema

### Diagrama de componentes

```
┌─────────────────────────────────────────────────────────────────────┐
│                         CLIENTE / PARCEIRO                          │
│              (HTTP + Bearer JWT + Idempotency-Key)                  │
└───────────────────────────────┬─────────────────────────────────────┘
                                │ REST
                                ▼
┌─────────────────────────────────────────────────────────────────────┐
│                    SPRING BOOT APPLICATION                          │
│  ┌─────────────┐  ┌──────────────┐  ┌──────────────────────────┐  │
│  │ Security    │  │ Controllers  │  │ Services                 │  │
│  │ JWT Filter  │─▶│ Auth/Credit  │─▶│ Credit / Partner / Idem  │  │
│  └─────────────┘  └──────────────┘  │ Reconciliation / Notify  │  │
│                                      └───────────┬──────────────┘  │
│  ┌─────────────┐  ┌──────────────┐              │                   │
│  │ Metrics     │  │ Exception    │              │                   │
│  │ Micrometer  │  │ Handler      │              │                   │
│  └─────────────┘  └──────────────┘              │                   │
└───────────────────────────────────┬─────────────┼───────────────────┘
                                    │             │
              ┌─────────────────────┼─────────────┼─────────────────┐
              │                     │             │                 │
              ▼                     ▼             ▼                 ▼
       ┌────────────┐        ┌──────────┐  ┌──────────┐    ┌────────────┐
       │ PostgreSQL │        │  Redis   │  │ RabbitMQ │    │  Actuator  │
       │  (dados)   │        │ (cache)  │  │ (eventos)│    │ (métricas) │
       └────────────┘        └──────────┘  └──────────┘    └────────────┘
```

### Camadas da aplicação

| Camada | Pacote | Responsabilidade |
|---|---|---|
| **Controller** | `controller` | Exposição HTTP, validação de entrada, mapeamento DTO |
| **Service** | `service` | Regras de negócio, orquestração, transações |
| **Repository** | `repository` | Acesso a dados JPA, queries customizadas, locks |
| **Domain** | `domain` | Entidades JPA e enums de domínio |
| **DTO** | `dto` | Objetos de request/response desacoplados da persistência |
| **Security** | `security` | JWT, filtros, handlers de erro de auth |
| **Config** | `config` | Beans de infra (Security, Redis, RabbitMQ, OpenAPI) |
| **Exception** | `exception` | Exceções de negócio e handler global |
| **Metrics** | `metrics` | Instrumentação Micrometer |
| **Messaging** | `messaging` | Consumer RabbitMQ |

### Annotations de bootstrap

A classe principal habilita capacidades transversais:

```kotlin
@SpringBootApplication
@EnableConfigurationProperties(AppSecurityProperties::class)
@EnableCaching          // Cache Redis de saldo
@EnableRetry            // Retry em optimistic lock
@EnableScheduling       // Job de conciliação
```

---

## 5. Estrutura do Projeto

```
GestaoCreditosParceiros/
├── build.gradle.kts              # Dependências, JaCoCo, Kotlin
├── docker-compose.yml            # Stack completa (PG + Redis + Rabbit + App)
├── Dockerfile                    # Multi-stage build (JDK 17 → JRE 17)
├── README.md                     # Guia operacional resumido
├── DIAGNOSTICO_SISTEMA.md        # Este documento
│
├── src/main/
│   ├── kotlin/com/vpsconsulting/creditos/
│   │   ├── GestaoCreditosParceirosApplication.kt
│   │   ├── config/
│   │   │   ├── AppSecurityProperties.kt
│   │   │   ├── InfrastructureConfig.kt   # RabbitMqConfig + RedisCacheConfig
│   │   │   ├── OpenApiConfig.kt
│   │   │   └── SecurityConfig.kt
│   │   ├── controller/
│   │   │   ├── AuthController.kt
│   │   │   └── CreditController.kt
│   │   ├── domain/
│   │   │   ├── PartnerAccount.kt
│   │   │   ├── Transaction.kt
│   │   │   ├── IdempotencyRecord.kt
│   │   │   └── TransactionType.kt        # Enums CREDITO/DEBITO, PENDENTE/CONCLUIDA/FALHA
│   │   ├── dto/
│   │   │   ├── AuthDtos.kt
│   │   │   ├── BalanceSnapshot.kt
│   │   │   └── CreditDtos.kt
│   │   ├── exception/
│   │   │   ├── BusinessException.kt
│   │   │   └── GlobalExceptionHandler.kt
│   │   ├── messaging/
│   │   │   └── NotificationConsumer.kt
│   │   ├── metrics/
│   │   │   └── CreditMetricsService.kt
│   │   ├── repository/
│   │   │   ├── PartnerAccountRepository.kt
│   │   │   ├── TransactionRepository.kt
│   │   │   └── IdempotencyRecordRepository.kt
│   │   ├── security/
│   │   │   ├── JwtService.kt
│   │   │   ├── JwtAuthenticationFilter.kt
│   │   │   └── JsonAuthenticationEntryPoint.kt
│   │   └── service/
│   │       ├── CreditService.kt
│   │       ├── PartnerAccountService.kt
│   │       ├── IdempotencyService.kt
│   │       ├── NotificationService.kt
│   │       └── ReconciliationService.kt
│   │
│   └── resources/
│       ├── application.yml
│       ├── logback-spring.xml
│       └── db/migration/V1__init_schema.sql
│
└── src/test/
    ├── kotlin/...                  # 51 testes (unitários + integração)
    └── resources/
        ├── application-test.yml      # Perfil test (H2, cache local, sem Redis/Rabbit)
        └── application-security-it.yml  # Perfil security-it (JWT real)
```

---

## 6. Modelo de Dados

### Diagrama entidade-relacionamento

```
┌─────────────────────┐         ┌─────────────────────────┐
│   partner_accounts  │         │      transactions       │
├─────────────────────┤         ├─────────────────────────┤
│ partner_id (PK)     │◀────────│ partner_id (FK)         │
│ balance             │    1:N  │ id (PK)                 │
│ version             │         │ type (CREDITO/DEBITO)   │
│ created_at          │         │ amount                  │
│ updated_at          │         │ description             │
│ CHECK balance >= 0  │         │ status                  │
└─────────────────────┘         │ idempotency_key (UNIQUE)│
                                │ failure_reason          │
                                │ created_at / updated_at │
                                └───────────┬─────────────┘
                                            │ 1:1
                                            ▼
                                ┌─────────────────────────┐
                                │   idempotency_records   │
                                ├─────────────────────────┤
                                │ idempotency_key (PK)    │
                                │ transaction_id (FK)     │
                                │ partner_id              │
                                │ created_at              │
                                └─────────────────────────┘
```

### Tabela `partner_accounts`

Representa a conta de créditos de um parceiro. O `partner_id` é a chave primária (UUID externo — o parceiro já existe no ecossistema B2B).

| Coluna | Tipo | Descrição |
|---|---|---|
| `partner_id` | UUID PK | Identificador do parceiro |
| `balance` | NUMERIC(19,2) | Saldo atual (≥ 0, constraint CHECK) |
| `version` | BIGINT | Campo de lock otimista (`@Version`) |
| `created_at` | TIMESTAMPTZ | Criação da conta |
| `updated_at` | TIMESTAMPTZ | Última alteração de saldo |

**Comportamento:** contas são criadas **lazy** na primeira operação (consulta, crédito ou débito) com saldo zero.

### Tabela `transactions`

Registro imutável (em partes) de cada operação financeira.

| Coluna | Tipo | Descrição |
|---|---|---|
| `id` | UUID PK | Identificador da transação |
| `partner_id` | UUID FK | Parceiro associado |
| `type` | VARCHAR | `CREDITO` ou `DEBITO` |
| `amount` | NUMERIC(19,2) | Valor (> 0, constraint CHECK) |
| `description` | VARCHAR(500) | Motivo da operação |
| `status` | VARCHAR | `PENDENTE`, `CONCLUIDA` ou `FALHA` |
| `idempotency_key` | VARCHAR(100) UNIQUE | Chave de idempotência |
| `failure_reason` | VARCHAR(500) | Motivo quando status = FALHA |
| `created_at` / `updated_at` | TIMESTAMPTZ | Auditoria temporal |

### Tabela `idempotency_records`

Índice auxiliar para rastrear chaves de idempotência e vincular à transação correspondente.

### Índices

| Índice | Colunas | Finalidade |
|---|---|---|
| `idx_transactions_partner_created` | `(partner_id, created_at DESC)` | Histórico paginado eficiente |
| `idx_transactions_status_updated` | `(status, updated_at)` | Job de conciliação |

### Migration

Gerenciada pelo **Flyway** (`V1__init_schema.sql`). Em produção, `spring.jpa.hibernate.ddl-auto=validate` — o Hibernate apenas valida o schema, não o altera.

---

## 7. Funcionalidades Implementadas

### 7.1 Autenticação — `POST /api/v1/auth/token`

**Controller:** `AuthController`  
**Segurança:** endpoint público (sem JWT prévio)

Obtém token JWT via fluxo **client credentials** (não é OAuth2 completo, mas segue o mesmo padrão conceitual).

**Request:**
```json
{
  "clientId": "partner-api",
  "clientSecret": "partner-secret"
}
```

**Response (200):**
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresIn": 3600
}
```

**Erros:**
- `401 Unauthorized` — credenciais inválidas

**Clientes padrão configurados:**

| clientId | clientSecret | Uso típico |
|---|---|---|
| `partner-api` | `partner-secret` | Integração de parceiros |
| `admin-api` | `admin-secret` | Operações administrativas |

---

### 7.2 Consultar Saldo — `GET /api/v1/partners/{partnerId}/balance`

**Controller:** `CreditController.getBalance`  
**Service:** `PartnerAccountService.getBalanceSnapshot`  
**Autenticação:** JWT obrigatório

Retorna saldo atual do parceiro. Se o parceiro nunca operou, a conta é criada automaticamente com saldo **R$ 0,00**.

**Response (200):**
```json
{
  "partnerId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "balance": 1750.00,
  "updatedAt": "2026-06-11T14:30:00Z"
}
```

**Detalhes técnicos:**
- Resultado cacheado no Redis (TTL 60s por padrão)
- Cache usa DTO `BalanceSnapshot` (não a entidade JPA) para serialização JSON correta de `Instant`
- Cache invalidado após cada crédito/débito bem-sucedido

---

### 7.3 Adicionar Créditos — `POST /api/v1/partners/{partnerId}/credits`

**Controller:** `CreditController.addCredit`  
**Service:** `CreditService.addCredit`  
**Headers obrigatórios:** `Idempotency-Key`, `Authorization: Bearer <token>`

**Request:**
```json
{
  "amount": 500.00,
  "description": "Bônus trimestral Q2"
}
```

**Validações:**
- `amount` ≥ 0,01 (`@DecimalMin`)
- `description` não vazio, máx. 500 caracteres
- `Idempotency-Key` com 8–100 caracteres

**Response (201 Created):**
```json
{
  "id": "...",
  "partnerId": "...",
  "type": "CREDITO",
  "amount": 500.00,
  "description": "Bônus trimestral Q2",
  "status": "CONCLUIDA",
  "createdAt": "...",
  "updatedAt": "...",
  "failureReason": null
}
```

**Efeitos colaterais:**
- Saldo incrementado atomicamente
- Cache de saldo invalidado
- Métrica `creditos.transactions.total{type=CREDITO,status=CONCLUIDA}` incrementada
- Se valor ≥ R$ 1.000,00 → mensagem publicada no RabbitMQ

---

### 7.4 Consumir Créditos — `POST /api/v1/partners/{partnerId}/credits/consume`

**Controller:** `CreditController.consumeCredit`  
**Service:** `CreditService.consumeCredit`

Mesma estrutura do crédito, porém debita saldo.

**Response de sucesso:** `201 Created`, `type: "DEBITO"`, `status: "CONCLUIDA"`

**Response de falha — saldo insuficiente:** `422 Unprocessable Entity`
```json
{
  "status": 422,
  "error": "Unprocessable Entity",
  "message": "Saldo insuficiente para o parceiro ... Solicitado: 100.00, Disponível: 50.00",
  "path": "/api/v1/partners/.../credits/consume"
}
```

**Comportamento em falha:**
- Transação persistida com `status: FALHA` e `failureReason: "Saldo insuficiente"`
- Saldo **não** é alterado
- Métrica registrada com `status=FALHA`

---

### 7.5 Histórico de Transações — `GET /api/v1/partners/{partnerId}/transactions`

**Parâmetros de query:**

| Parâmetro | Padrão | Validação | Descrição |
|---|---|---|---|
| `page` | 0 | `@Min(0)` | Página (zero-based) |
| `size` | 20 | `@Min(1)` `@Max(100)` | Itens por página |

**Response (200):**
```json
{
  "content": [ { "...TransactionResponse..." } ],
  "page": 0,
  "size": 20,
  "totalElements": 42,
  "totalPages": 3
}
```

Ordenação: `created_at DESC` (mais recentes primeiro).

---

## 8. Fluxos de Processamento

### 8.1 Fluxo de crédito (happy path)

```mermaid
sequenceDiagram
    participant C as Cliente
    participant API as CreditController
    participant CS as CreditService
    participant IS as IdempotencyService
    participant PAS as PartnerAccountService
    participant DB as PostgreSQL
    participant R as Redis
    participant MQ as RabbitMQ

    C->>API: POST /credits + Idempotency-Key
    API->>CS: addCredit()
    CS->>IS: validateKey()
    CS->>IS: findExistingTransaction()
    alt chave já existe
        IS-->>CS: transação existente
        CS-->>API: TransactionResponse
    else nova operação
        CS->>PAS: getOrCreateAccount()
        CS->>IS: register(transaction PENDENTE)
        CS->>PAS: getAccountForUpdate() [PESSIMISTIC_WRITE]
        PAS->>DB: UPDATE balance
        CS->>PAS: evictBalanceCache()
        PAS->>R: invalida cache
        CS->>DB: status = CONCLUIDA
        opt amount >= R$ 1000
            CS->>MQ: notification_sent
        end
        CS-->>API: TransactionResponse
    end
    API-->>C: 201 Created
```

### 8.2 Fluxo de débito com saldo insuficiente

```mermaid
sequenceDiagram
    participant C as Cliente
    participant CS as CreditService
    participant PAS as PartnerAccountService
    participant DB as PostgreSQL

    C->>CS: consumeCredit()
    CS->>PAS: getAccountForUpdate()
    PAS-->>CS: balance = 50.00
    Note over CS: amount solicitado = 100.00
    CS->>DB: save transaction (FALHA)
    CS-->>C: 422 InsufficientBalanceException
```

### 8.3 Ciclo de vida de uma transação

```
                    ┌───────────┐
                    │  PENDENTE │  ← estado inicial ao registrar
                    └─────┬─────┘
                          │
            ┌─────────────┼─────────────┐
            ▼             ▼             ▼
     processamento   conciliação    (retry)
     imediato OK     (job 60s)
            │             │
            ▼             ▼
     ┌───────────┐  ┌───────────┐
     │ CONCLUIDA │  │   FALHA   │  ← débito sem saldo
     └───────────┘  └───────────┘
```

---

## 9. Idempotência

### Requisito

Toda operação de crédito/débito **exige** o header HTTP:

```
Idempotency-Key: <string de 8 a 100 caracteres>
```

### Implementação (`IdempotencyService`)

| Etapa | Método | Comportamento |
|---|---|---|
| Validação | `validateKey()` | Rejeita null, vazio ou tamanho inválido → `400 Bad Request` |
| Lookup | `findExistingTransaction()` | Busca por chave única no banco |
| Registro | `register()` | Persiste transação + registro de idempotência |

### Matriz de comportamento

| Cenário | Resultado HTTP | Comportamento |
|---|---|---|
| Chave ausente/inválida | `400` | `InvalidIdempotencyKeyException` |
| Mesma chave, mesma operação (retry) | `201` (original) | Retorna transação existente sem reprocessar |
| Mesma chave, payload diferente (race) | `409` | `IdempotencyConflictException` |
| Chave duplicada no insert (concorrência) | `201` ou `409` | Tratamento via `DataIntegrityViolationException` |

### Garantias de banco

- Constraint `UNIQUE` em `transactions.idempotency_key`
- Tabela `idempotency_records` como registro complementar

### Observação importante

Quando a chave já existe e é encontrada via `findExistingTransaction()`, o sistema retorna a transação original **sem comparar payload**. A validação de conflito de payload ocorre principalmente no caminho de insert concorrente (`register()`). Em retentativas idempotentes normais, o comportamento é seguro; em reutilização maliciosa da mesma chave com payload diferente após a primeira transação já persistida, o retorno será a transação original (não um 409).

---

## 10. Controle de Concorrência

Operações simultâneas no mesmo parceiro são críticas (ex.: dois débitos ao mesmo tempo). O sistema usa **estratégia em duas camadas**:

### Camada 1 — Lock pessimista

```kotlin
@Lock(LockModeType.PESSIMISTIC_WRITE)
fun findByPartnerIdForUpdate(partnerId: UUID): Optional<PartnerAccount>
```

- Executado dentro de transação JPA
- Serializa alterações de saldo **por parceiro**
- Impede leitura/escrita concorrente durante crédito/débito

### Camada 2 — Lock otimista

```kotlin
@Version
var version: Long = 0  // em PartnerAccount
```

- Hibernate incrementa `version` a cada update
- Conflito → `ObjectOptimisticLockingFailureException`

### Camada 3 — Spring Retry

```kotlin
@Retryable(
    retryFor = [ObjectOptimisticLockingFailureException::class],
    maxAttempts = 3,
    backoff = Backoff(delay = 100, multiplier = 2.0)
)
```

Aplicado em `processCredit`, `processDebit` e `doProcessCredit`/`doProcessDebit`.

**Backoff:** 100ms → 200ms → 400ms (até 3 tentativas)

### Constraint de banco

`CHECK (balance >= 0)` em `partner_accounts` — última linha de defesa contra saldo negativo.

---

## 11. Cache com Redis

### Configuração (`RedisCacheConfig`)

| Propriedade | Padrão | Descrição |
|---|---|---|
| `app.cache.ttl-seconds` | 60 | TTL do cache de saldo |
| Cache name | `partner-balance` | Nome lógico do cache |
| Serializador | `Jackson2JsonRedisSerializer<BalanceSnapshot>` | JSON com suporte a `Instant` e Kotlin |

**Módulos Jackson registrados:** `JavaTimeModule`, `kotlinModule()`

### Annotations

```kotlin
@Cacheable(cacheNames = ["partner-balance"], key = "#partnerId")
fun getBalanceSnapshot(partnerId: UUID): BalanceSnapshot

@CacheEvict(cacheNames = ["partner-balance"], key = "#partnerId")
fun evictBalanceCache(partnerId: UUID)
```

### Por que `BalanceSnapshot` e não `PartnerAccount`?

Entidades JPA cacheadas causavam erros de deserialização (`LinkedHashMap` vs entidade, `Instant` sem módulo JSR310). A solução foi cachear um **DTO imutável** dedicado.

### Perfil de teste

No perfil `test`, Redis é desabilitado e substituído por `ConcurrentMapCacheManager` (cache in-memory).

---

## 12. Conciliação de Transações

### Problema resolvido

Transações iniciam como `PENDENTE` e são processadas imediatamente. Porém, falhas parciais (timeout, crash, deadlock) podem deixar transações pendentes indefinidamente.

### Implementação (`ReconciliationService`)

| Config | Padrão | Descrição |
|---|---|---|
| `app.reconciliation.interval-ms` | 60000 | Intervalo entre execuções (60s) |
| `app.reconciliation.pending-threshold-seconds` | 30 | Idade mínima para reprocessar |
| `app.reconciliation.batch-size` | 50 | Máximo por ciclo |

### Algoritmo

1. `@Scheduled(fixedDelay = interval-ms)` dispara o job
2. Query: transações `PENDENTE` com `updatedAt < now() - 30s`
3. Para cada transação: `creditService.reconcilePendingTransaction()`
4. Créditos pendentes → reprocessados normalmente
5. Débitos pendentes sem saldo → marcados `FALHA` (sem propagar exceção)

### Logs emitidos

```
reconciliation_started count=N
reconciliation_resolved transactionId=...
reconciliation_failed transactionId=... (exceção inesperada)
```

---

## 13. Notificações Assíncronas (RabbitMQ)

### Configuração de topologia (`RabbitMqConfig`)

| Componente | Nome padrão | Tipo |
|---|---|---|
| Exchange | `creditos.exchange` | Direct, durable |
| Queue | `creditos.notifications.queue` | Durable |
| Routing Key | `creditos.notifications` | Binding exchange → queue |

> **Perfil:** `RabbitMqConfig` ativo apenas fora dos perfis `test` e `security-it`.

### Publicação (`NotificationService`)

**Gatilho:** transações com `amount >= app.notification.significant-threshold` (padrão **R$ 1.000,00**)

**Payload JSON publicado:**
```json
{
  "transactionId": "uuid",
  "partnerId": "uuid",
  "type": "CREDITO",
  "amount": 2000.00,
  "description": "Bônus trimestral",
  "status": "CONCLUIDA",
  "timestamp": "2026-06-11T14:30:00Z"
}
```

**Resiliência na publicação:**
```kotlin
@Retryable(maxAttempts = 3, backoff = @Backoff(delay = 500, multiplier = 2.0))
fun sendNotification(transaction: Transaction)

@Recover
fun recoverSendNotification(ex: Exception, transaction: Transaction)
// log: notification_failed
```

### Consumo (`NotificationConsumer`)

```kotlin
@RabbitListener(queues = ["\${app.rabbitmq.queue}"])
fun handleNotification(payload: Map<String, Any?>)
// log: notification_received transactionId=... partnerId=... type=... amount=... status=...
```

Simula um sistema externo (ERP, CRM, alertas) consumindo eventos de alto valor.

---

## 14. Autenticação e Segurança (JWT)

### Fluxo de autenticação

```mermaid
sequenceDiagram
    participant C as Cliente
    participant A as AuthController
    participant J as JwtService
    participant F as JwtAuthenticationFilter
    participant API as CreditController

    C->>A: POST /auth/token (clientId + clientSecret)
    A->>J: authenticate() + generateToken()
    A-->>C: accessToken (JWT HS256, exp 1h)

    C->>F: Authorization: Bearer <token>
    F->>J: validateToken()
    J-->>F: Claims (subject = clientId)
    F->>API: SecurityContext autenticado
    API-->>C: 200 OK
```

### Detalhes do token JWT

| Claim / Propriedade | Valor |
|---|---|
| Algoritmo | HS256 (HMAC-SHA) |
| Subject | `clientId` autenticado |
| Issuer | `gestao-creditos-parceiros` |
| Expiração | 3600s (1 hora, configurável) |
| Secret | `JWT_SECRET` env var (mín. 32 chars recomendado) |

### Configuração de segurança (`SecurityConfig`)

| Rota | Acesso |
|---|---|
| `POST /api/v1/auth/token` | Público |
| `/actuator/health`, `/actuator/info` | Público |
| `/swagger-ui/**`, `/api-docs/**` | Público |
| `/api/v1/**` | **Autenticado (JWT)** |
| Demais rotas | **Negado (403)** |

**Características:**
- CSRF desabilitado (API stateless)
- Sessão: `STATELESS` (sem HttpSession)
- Respostas de erro JSON padronizadas (`JsonAuthenticationEntryPoint`, `JsonAccessDeniedHandler`)

### Endpoints Actuator protegidos

`/actuator/metrics` e `/actuator/prometheus` **exigem JWT** (não estão em `permitAll`). Requisições sem token retornam `401`; com token válido mas sem role específica, retornam `403` via `denyAll()` implícito ou `AccessDeniedHandler`.

---

## 15. Métricas e Observabilidade

### Métricas customizadas (`CreditMetricsService`)

| Métrica | Tipo | Tags | Descrição |
|---|---|---|---|
| `creditos.transactions.total` | Counter | `type`, `status` | Total de transações processadas |
| `creditos.transaction.processing.duration` | Timer | `type` | Latência de processamento (p50, p95, p99) |

### Endpoints Actuator

| Endpoint | Descrição |
|---|---|
| `/actuator/health` | Saúde da app e dependências |
| `/actuator/info` | Informações da aplicação |
| `/actuator/metrics` | Lista e detalhe de métricas |
| `/actuator/prometheus` | Exportação formato Prometheus |

### Health check Docker

O `Dockerfile` inclui health check via `wget` em `/actuator/health` a cada 30s.

---

## 16. Tratamento de Erros

### Hierarquia de exceções

```
RuntimeException
└── BusinessException (status HTTP configurável)
    ├── InsufficientBalanceException     → 422
    ├── PartnerNotFoundException         → 404
    ├── IdempotencyConflictException     → 409
    └── InvalidIdempotencyKeyException   → 400
```

### Handler global (`GlobalExceptionHandler`)

| Exceção | HTTP | Mensagem típica |
|---|---|---|
| `BusinessException` | conforme `status` | Mensagem de negócio |
| `MissingRequestHeaderException` | 400 | Header obrigatório ausente: Idempotency-Key |
| `MethodArgumentNotValidException` | 400 | Campos de validação (ex.: amount) |
| `ObjectOptimisticLockingFailureException` | 409 | Conflito de concorrência. Tente novamente. |
| `Exception` (genérica) | 500 | Erro interno do servidor |

### Formato padronizado (`ErrorResponse`)

```json
{
  "timestamp": "2026-06-11T14:30:00Z",
  "status": 422,
  "error": "Unprocessable Entity",
  "message": "Saldo insuficiente para o parceiro ...",
  "path": "/api/v1/partners/.../credits/consume"
}
```

---

## 17. Logs Estruturados

### Configuração (`logback-spring.xml`)

- **Encoder:** Logstash JSON (`net.logstash.logback.encoder.LogstashEncoder`)
- **Campos customizados:** `service`, `appName`
- **MDC:** suporte a `traceId` (preparado para tracing distribuído)

### Eventos de negócio logados

| Evento | Nível | Contexto |
|---|---|---|
| `credit_processed` | INFO | transactionId, partnerId, amount |
| `debit_processed` | INFO | transactionId, partnerId, amount |
| `debit_failed_insufficient_balance` | WARN | transactionId, partnerId |
| `idempotency_conflict` | WARN | key |
| `notification_sent` | INFO | transactionId, partnerId, amount |
| `notification_received` | INFO | payload completo (consumer) |
| `notification_failed` | ERROR | após esgotar retries RabbitMQ |
| `reconciliation_started/resolved/failed` | INFO/ERROR | transactionId, count |
| `business_error` | WARN | path, message |
| `optimistic_lock_conflict` | WARN | path |
| `unexpected_error` | ERROR | path + stack trace |

---

## 18. Configuração da Aplicação

### Variáveis de ambiente principais

| Variável | Padrão | Descrição |
|---|---|---|
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/creditos` | URL JDBC |
| `SPRING_DATASOURCE_USERNAME` | `creditos` | Usuário DB |
| `SPRING_DATASOURCE_PASSWORD` | `creditos` | Senha DB |
| `SPRING_DATA_REDIS_HOST` | `localhost` | Host Redis |
| `SPRING_RABBITMQ_HOST` | `localhost` | Host RabbitMQ |
| `JWT_SECRET` | (default em yml) | Chave HMAC JWT |
| `SERVER_PORT` | `8080` | Porta HTTP |
| `APP_PORT` | `8080` | Porta exposta no Docker Compose |

### Pool de conexões HikariCP

```yaml
hikari:
  maximum-pool-size: 20
  minimum-idle: 5
  connection-timeout: 30000
```

### Perfis Spring

| Perfil | Uso | Características |
|---|---|---|
| *(default)* | Produção / Docker | PostgreSQL, Redis, RabbitMQ, JWT ativo |
| `test` | Testes de integração | H2 in-memory, cache local, security permitAll, reconciliation desacelerado |
| `security-it` | Testes de segurança | H2, JWT real (`SecurityConfig` ativo), sem Redis/Rabbit |

---

## 19. Infraestrutura e Deploy

### Docker Compose

```bash
docker compose up --build
```

**Ordem de inicialização:**
1. PostgreSQL, Redis, RabbitMQ sobem com healthchecks
2. App aguarda todos healthy (`depends_on: condition: service_healthy`)
3. App exposta em `${APP_PORT:-8080}:8080`

**Porta alternativa (8080 ocupada):**
```powershell
$env:APP_PORT="8090"
docker compose up --build -d
```

### Dockerfile (multi-stage)

1. **Build:** `eclipse-temurin:17-jdk-alpine` → `./gradlew bootJar -x test`
2. **Runtime:** `eclipse-temurin:17-jre-alpine`, usuário não-root `spring`
3. **JVM flags:** `-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0`

### Execução local (sem container da app)

```bash
docker compose up postgres redis rabbitmq -d
./gradlew bootRun
```

---

## 20. Documentação da API (OpenAPI/Swagger)

### URLs

| Recurso | URL |
|---|---|
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI JSON | http://localhost:8080/api-docs |

### Configuração (`OpenApiConfig`)

- Título, descrição, versão, contato e licença MIT
- Esquema de segurança `bearer-jwt` (HTTP Bearer)
- Security requirement global (exceto endpoints marcados com `@SecurityRequirements` no auth)
- Server URL dinâmico: `http://localhost:{server.port}`

### Annotations nos controllers

- `@Tag`, `@Operation`, `@ApiResponses` em todos os endpoints
- `@Schema` nos DTOs com exemplos e descrições
- `@Parameter` documentando `Idempotency-Key` como header obrigatório

---

## 21. Estratégia de Testes

### Visão geral

**55 testes automatizados** cobrindo unitários, integração, concorrência e segurança.

```bash
./gradlew test jacocoTestReport
```

### Testes de integração (Spring Boot + H2)

| Classe | Cenários |
|---|---|
| `GestaoCreditosParceirosApplicationTest` | Smoke test — contexto Spring carrega |
| `CreditServiceIntegrationTest` | Saldo zero, crédito, débito, saldo insuficiente, idempotência, histórico, chave inválida, reconciliação |
| `CreditControllerIntegrationTest` | Endpoints REST, validações HTTP, consume com sucesso |
| `ReconciliationServiceIntegrationTest` | Crédito pendente stale → CONCLUIDA; débito pendente sem saldo → FALHA |
| `AuthControllerIntegrationTest` | Token válido e credenciais inválidas |
| `ConcurrentCreditApiIntegrationTest` | Requisições HTTP paralelas — consistência de saldo e ausência de saldo negativo |
| `CreditServiceRetryIntegrationTest` | Retry automático em `processCredit`/`processDebit` após `ObjectOptimisticLockingFailureException` |

### Testes de concorrência e retry

| Classe | O que valida |
|---|---|
| `ConcurrentCreditApiIntegrationTest` | 8 threads simultâneas via MockMvc; saldo = soma das transações `CONCLUIDA`; débitos paralelos não deixam saldo negativo |
| `CreditServiceRetryIntegrationTest` | `@Retryable` reexecuta processamento após falha simulada de lock otimista no `save` da conta |

### Testes de segurança (perfil `security-it`)

| Classe | Cenários |
|---|---|
| `SecurityIntegrationTest` | 401 sem token; 200 com JWT válido |

### Testes unitários

| Classe | Componente testado |
|---|---|
| `GlobalExceptionHandlerTest` | Todos os handlers de exceção |
| `IdempotencyServiceTest` | Validação, registro, conflitos, duplicatas |
| `NotificationServiceTest` | Threshold, publish, recover |
| `NotificationConsumerTest` | Processamento de payload |
| `JwtServiceTest` | Autenticação, geração e validação JWT |
| `JwtAuthenticationFilterTest` | Token válido/inválido/ausente |
| `JsonAuthenticationEntryPointTest` | Respostas 401/403 JSON |
| `CreditMetricsServiceTest` | Counter e Timer Micrometer |
| `OpenApiConfigTest` | Metadados OpenAPI |
| `InfrastructureConfigTest` | Beans RabbitMQ e Redis cache |

### Configurações de teste

**`TestInfrastructureConfig`** (perfis `test | security-it`):
- Mock de `RabbitTemplate`
- `ConcurrentMapCacheManager` substituindo Redis

**`TestSecurityConfig`** (perfil `test`):
- `permitAll()` — facilita testes de controller/service sem JWT

---

## 22. Cobertura de Código (JaCoCo)

Relatório gerado automaticamente após `./gradlew test`:

```
build/reports/jacoco/test/html/index.html
```

### Métricas atuais

| Métrica | Cobertura |
|---|---|
| Instruções | **95%** |
| Branches | **80%** |
| Linhas | **98%** |

### Exclusão JaCoCo

A classe bootstrap `GestaoCreditosParceirosApplication` (incluindo `main()`) é excluída do relatório — não há valor em testar o entrypoint JVM.

### Pacotes com cobertura total (100%)

- `security`
- `controller`
- `metrics`
- `messaging`

### Gaps remanescentes

Branches não cobertos concentram-se em:
- Alguns branches de `SecurityConfig` (rotas negadas)
- Caminhos de `@Recover` do RabbitMQ em falha real de broker

---

## 23. Pontos de Atenção e Limitações

| # | Ponto | Detalhe |
|---|---|---|
| 1 | **Autenticação simplificada** | Client credentials em mapa YAML, não OAuth2/OIDC completo |
| 2 | **Sem RBAC granular** | Todo JWT autenticado tem a mesma permissão (`ROLE_API_CLIENT`) |
| 3 | **Actuator parcialmente aberto** | `/metrics` e `/prometheus` exigem JWT mas qualquer client válido acessa |
| 4 | **Idempotência e payload** | Reutilização de chave após transação existente retorna original sem comparar payload |
| 5 | **Notificações fire-and-forget** | Falha definitiva no RabbitMQ apenas logada (`@Recover`), sem DLQ configurada |
| 6 | **Conciliação batch** | Máximo 50 transações por ciclo — filas grandes podem demorar múltiplos ciclos |
| 7 | **Cache eventual consistency** | Saldo cacheado por até 60s; invalidado após mutações, mas leituras concorrentes podem ver stale brevemente |
| 8 | **Parceiro identificado por UUID externo** | Não há CRUD de parceiros — UUID é assumido válido |
| 9 | **Timezone** | Hibernate configurado para UTC; clientes devem tratar conversão |

---

## 25. Atendimento aos Requisitos do Desafio

Checklist formal dos requisitos do enunciado técnico e como o projeto os atende.

### 25.1 Alta concorrência e prevenção de race conditions — **Atendido**

| Mecanismo | Implementação | Arquivo / evidência |
|---|---|---|
| Lock pessimista | `PESSIMISTIC_WRITE` ao alterar saldo | `PartnerAccountRepository.findByPartnerIdForUpdate` |
| Lock otimista | Campo `@Version` na conta | `PartnerAccount.version` |
| Retry em conflito | `@Retryable` (3 tentativas, backoff exponencial) | `CreditService.processCredit/processDebit` |
| Idempotência | Header `Idempotency-Key` + constraint UNIQUE | `IdempotencyService`, migration SQL |
| Constraint de saldo | `CHECK (balance >= 0)` | `V1__init_schema.sql` |
| Transações ACID | PostgreSQL + `@Transactional` | `CreditService`, Flyway |
| Teste automatizado | Requisições HTTP paralelas (8 threads) | `ConcurrentCreditApiIntegrationTest` |

**Teste de concorrência:** `ConcurrentCreditApiIntegrationTest` dispara requisições simultâneas com `CyclicBarrier` e verifica que:
- o saldo permanece igual à soma das transações de crédito concluídas;
- débitos paralelos nunca resultam em saldo negativo;
- crédito inicial = saldo remanescente + total debitado.

### 25.2 Mecanismos de cache para performance — **Atendido**

| Aspecto | Detalhe |
|---|---|
| Backend | Redis (produção) / cache in-memory (testes) |
| Dado cacheado | Consulta de saldo (`GET /balance`) |
| TTL | 60 segundos (`app.cache.ttl-seconds`) |
| Invalidação | `@CacheEvict` após crédito/débito |
| Serialização | DTO `BalanceSnapshot` (evita problemas com entidade JPA) |

### 25.3 Tratamento de erros e retry — **Atendido**

| Camada | Recurso |
|---|---|
| Erros de negócio | `BusinessException` + subclasses (400, 404, 409, 422) |
| Validação de entrada | Bean Validation + `MethodArgumentNotValidException` → 400 |
| Conflito de concorrência | `ObjectOptimisticLockingFailureException` → 409 |
| Erro genérico | Handler global → 500 JSON padronizado |
| Retry crédito/débito | Spring Retry em conflito de lock otimista |
| Retry notificação | 3 tentativas + `@Recover` no RabbitMQ |
| Conciliação | Job agendado reprocessa transações `PENDENTE` |
| Teste de retry | `CreditServiceRetryIntegrationTest` simula falha de lock e confirma 2ª tentativa |

**Formato de erro padronizado (`ErrorResponse`):**
```json
{
  "timestamp": "2026-06-11T14:30:00Z",
  "status": 422,
  "error": "Unprocessable Entity",
  "message": "Saldo insuficiente para o parceiro ...",
  "path": "/api/v1/partners/.../credits/consume"
}
```

### 25.4 Apenas API REST (sem interface de usuário) — **Atendido**

- Exposição exclusiva via `@RestController` (`AuthController`, `CreditController`).
- Sem frontend (HTML/JS/React/Thymeleaf) de produto.
- Swagger UI é **documentação da API**, não interface de usuário final.
- Integração B2B via HTTP + JSON + JWT Bearer.

### Resumo executivo

| Requisito | Status |
|---|---|
| Alta concorrência / anti race condition | ✅ Implementado + testado |
| Cache para performance | ✅ Redis + TTL + invalidação |
| Tratamento de erros + retry | ✅ Handler global + Spring Retry |
| Somente API REST | ✅ Sem UI de produto |

---

## 24. Referência Rápida de Endpoints

| Método | Rota | Auth | Idempotency-Key | Descrição |
|---|---|---|---|---|
| `POST` | `/api/v1/auth/token` | Não | Não | Obter JWT |
| `GET` | `/api/v1/partners/{id}/balance` | JWT | Não | Consultar saldo |
| `POST` | `/api/v1/partners/{id}/credits` | JWT | **Sim** | Adicionar créditos |
| `POST` | `/api/v1/partners/{id}/credits/consume` | JWT | **Sim** | Consumir créditos |
| `GET` | `/api/v1/partners/{id}/transactions` | JWT | Não | Histórico paginado |
| `GET` | `/actuator/health` | Não | Não | Health check |
| `GET` | `/actuator/prometheus` | JWT | Não | Métricas Prometheus |
| `GET` | `/swagger-ui.html` | Não | Não | Documentação interativa |

### Códigos HTTP por operação

| Operação | Sucesso | Erros comuns |
|---|---|---|
| Crédito | 201 | 400 (validação/key), 401, 409 (conflito) |
| Débito | 201 | 400, 401, 422 (saldo), 409 |
| Saldo | 200 | 401 |
| Histórico | 200 | 401 |
| Token | 200 | 401 (credenciais) |

---

## Apêndice — Exemplo de sessão completa (cURL)

```bash
PARTNER_ID="3fa85f64-5717-4562-b3fc-2c963f66afa6"

# 1. Autenticar
TOKEN=$(curl -s -X POST http://localhost:8080/api/v1/auth/token \
  -H "Content-Type: application/json" \
  -d '{"clientId":"partner-api","clientSecret":"partner-secret"}' \
  | jq -r .accessToken)

# 2. Consultar saldo inicial
curl -s http://localhost:8080/api/v1/partners/$PARTNER_ID/balance \
  -H "Authorization: Bearer $TOKEN" | jq

# 3. Creditar R$ 2.000 (dispara notificação RabbitMQ)
curl -s -X POST http://localhost:8080/api/v1/partners/$PARTNER_ID/credits \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: demo-credit-001" \
  -d '{"amount": 2000.00, "description": "Crédito inicial"}' | jq

# 4. Debitar R$ 250
curl -s -X POST http://localhost:8080/api/v1/partners/$PARTNER_ID/credits/consume \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: demo-debit-001" \
  -d '{"amount": 250.00, "description": "Venda #999"}' | jq

# 5. Saldo esperado: R$ 1.750,00
curl -s http://localhost:8080/api/v1/partners/$PARTNER_ID/balance \
  -H "Authorization: Bearer $TOKEN" | jq

# 6. Histórico
curl -s "http://localhost:8080/api/v1/partners/$PARTNER_ID/transactions?page=0&size=10" \
  -H "Authorization: Bearer $TOKEN" | jq
```

---

*Documento gerado com base no código-fonte v1.0.0 do projeto Gestão de Créditos para Parceiros — VPS Consulting.*
