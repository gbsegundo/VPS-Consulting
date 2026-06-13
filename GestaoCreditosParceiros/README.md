# Gestão de Créditos para Parceiros

Microserviço REST em **Kotlin + Spring Boot** para gestão de créditos B2B de parceiros, projetado para alta concorrência, idempotência, conciliação de transações pendentes e notificações assíncronas.

> 📋 **Documentação completa:** consulte o [Diagnóstico do Sistema](DIAGNOSTICO_SISTEMA.md) para visão detalhada de funcionalidades, arquitetura, fluxos e aspectos técnicos.

## Sumário

- [Diagnóstico do Sistema (documentação completa)](DIAGNOSTICO_SISTEMA.md)
- [Arquitetura](#arquitetura)
- [Decisões Técnicas](#decisões-técnicas)
- [Pré-requisitos](#pré-requisitos)
- [Execução com Docker (recomendado)](#execução-com-docker-recomendado)
- [Execução local](#execução-local)
- [Configuração do PostgreSQL](#configuração-do-postgresql)
- [API REST](#api-rest)
- [Idempotência](#idempotência)
- [Conciliação](#conciliação)
- [Notificações](#notificações)
- [Autenticação JWT](#autenticação-jwt)
- [Métricas Micrometer](#métricas-micrometer)
- [Consumer RabbitMQ](#consumer-rabbitmq)
- [Testes](#testes)
- [Monitoramento](#monitoramento)
- [Exemplos com cURL](#exemplos-com-curl)

---

## Arquitetura

```
┌─────────────┐     ┌──────────────┐     ┌─────────────┐
│   Cliente   │────▶│  Spring Boot │────▶│ PostgreSQL  │
│   (REST)    │     │     API      │     │  (ACID)     │
└─────────────┘     └──────┬───────┘     └─────────────┘
                           │
                    ┌──────┴───────┐
                    │              │
               ┌────▼────┐   ┌─────▼─────┐
               │  Redis  │   │ RabbitMQ  │
               │ (cache) │   │ (notify)  │
               └─────────┘   └───────────┘
```

### Componentes

| Componente | Responsabilidade |
|---|---|
| `CreditController` | Endpoints REST |
| `CreditService` | Regras de negócio e processamento |
| `PartnerAccountService` | Gestão de saldo com lock pessimista |
| `IdempotencyService` | Garantia de idempotência |
| `ReconciliationService` | Job agendado para transações pendentes |
| `NotificationService` | Publicação de eventos significativos |
| `NotificationConsumer` | Consumo e log de notificações (demonstração) |
| `JwtService` / `SecurityConfig` | Autenticação JWT stateless |
| `CreditMetricsService` | Métricas de transações e latência |

---

## Decisões Técnicas

### PostgreSQL
Escolhido por garantir **ACID**, integridade referencial e suporte nativo a transações concorrentes — essencial para evitar inconsistências de saldo.

### Controle de concorrência
- **Lock pessimista (`PESSIMISTIC_WRITE`)** em operações de crédito/débito para serializar alterações de saldo por parceiro.
- **Lock otimista (`@Version`)** na entidade `PartnerAccount` como segunda camada de proteção.
- **Spring Retry** com backoff exponencial em conflitos de concorrência.

### Cache (Redis)
Consultas de saldo são cacheadas com TTL configurável (padrão: 60s). O cache é invalidado após cada operação de crédito/débito.

### Idempotência
Header obrigatório `Idempotency-Key` (8–100 caracteres). Chaves duplicadas com o mesmo payload retornam a transação original; payloads diferentes geram `409 Conflict`.

### Conciliação
Job `@Scheduled` executa a cada 60s, processando transações `PENDENTE` com mais de 30s sem atualização — cobre falhas de comunicação ou interrupções no processamento.

### Mensageria (RabbitMQ)
Transações com valor ≥ R$ 1.000,00 disparam notificação assíncrona simulando integração com sistema externo. Retry automático (3 tentativas) com `@Recover` para log de falhas.

### Logs estruturados
Logback + Logstash Encoder produz logs JSON com campos padronizados para observabilidade.

---

## Pré-requisitos

**Opção Docker (recomendada):**
- Docker 24+
- Docker Compose v2+

**Opção local:**
- JDK 17+
- PostgreSQL 16+
- Redis 7+
- RabbitMQ 3.13+

---

## Execução com Docker (recomendado)

Um único comando sobe toda a stack (PostgreSQL, Redis, RabbitMQ e aplicação):

```bash
docker compose up --build
```

Aguarde os healthchecks. A aplicação estará disponível em:

| Recurso | URL |
|---|---|
| API | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI JSON | http://localhost:8080/api-docs |
| Health | http://localhost:8080/actuator/health |
| RabbitMQ Management | http://localhost:15672 (guest/guest) |

Para parar:

```bash
docker compose down
```

Para remover volumes:

```bash
docker compose down -v
```

---

## Execução local

1. Suba as dependências (ou use apenas infra via Docker):

```bash
docker compose up postgres redis rabbitmq -d
```

2. Execute a aplicação:

```bash
./gradlew bootRun
```

Windows:

```powershell
.\gradlew.bat bootRun
```

---

## Configuração do PostgreSQL

Ajuste **usuário, senha e URL** de conexão conforme o ambiente em que a aplicação será executada. Os valores padrão estão em `src/main/resources/application.yml` e podem ser sobrescritos por variáveis de ambiente.

### Valores por ambiente

| Ambiente | URL (exemplo) | Usuário | Senha | Onde configurar |
|---|---|---|---|---|
| **Docker Compose (app + postgres)** | `jdbc:postgresql://postgres:5432/creditos` | `creditos` | `creditos` | `docker-compose.yml` (serviço `app`) |
| **Local + infra Docker** | `jdbc:postgresql://localhost:5432/creditos` | `creditos` | `creditos` | Padrão do `application.yml` |
| **PostgreSQL instalado localmente** | `jdbc:postgresql://localhost:5432/creditos` | conforme sua instalação (ex.: `postgres`) | conforme sua instalação | Variáveis de ambiente ou `application.yml` |

### Variáveis de ambiente (aplicação)

```bash
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/creditos
SPRING_DATASOURCE_USERNAME=creditos
SPRING_DATASOURCE_PASSWORD=creditos
```

### Provisionamento automático na primeira execução

Na primeira subida contra um PostgreSQL local, a aplicação tenta (antes do Flyway):

1. Conectar no database `postgres` com credenciais de **administrador**
2. Criar o role `creditos` com senha `creditos` (se não existir)
3. Criar o database `creditos` com owner `creditos` (se não existir)
4. Conceder privilégios ao usuário da aplicação

Credenciais de admin (somente para esse provisionamento):

```bash
SPRING_DATASOURCE_ADMIN_USERNAME=postgres
SPRING_DATASOURCE_ADMIN_PASSWORD=sua-senha-admin
```

Windows (PowerShell) — exemplo PostgreSQL local na primeira vez:

```powershell
$env:SPRING_DATASOURCE_ADMIN_USERNAME="postgres"
$env:SPRING_DATASOURCE_ADMIN_PASSWORD="123456"
.\gradlew.bat bootRun
```

A aplicação usa `creditos` / `creditos` por padrão (`SPRING_DATASOURCE_USERNAME` e `SPRING_DATASOURCE_PASSWORD`). Se o admin falhar, ela tenta provisionar com as credenciais da aplicação (útil no Docker, onde o usuário `creditos` já é superusuário).

Logs esperados:

```
database_provisioning creating role=creditos
database_provisioning creating database=creditos owner=creditos
```

Com **Docker Compose** (`POSTGRES_USER=creditos`), usuário e banco já existem — o provisionamento apenas valida e não altera nada.

### Ajuste manual (opcional)

Se preferir criar manualmente no PostgreSQL:

```sql
CREATE ROLE creditos WITH LOGIN PASSWORD 'creditos';
CREATE DATABASE creditos OWNER creditos;
```

Windows (PowerShell) — apenas se o usuário da app for diferente do padrão:

```powershell
$env:SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5432/creditos"
$env:SPRING_DATASOURCE_USERNAME="postgres"
$env:SPRING_DATASOURCE_PASSWORD="sua-senha"
.\gradlew.bat bootRun
```

Se a conexão falhar, confira que o PostgreSQL está em execução e que usuário/senha correspondem ao ambiente escolhido.

---

## API REST

Base URL: `http://localhost:8080/api/v1/partners/{partnerId}`

### Consultar saldo

```http
GET /api/v1/partners/{partnerId}/balance
```

**Resposta 200:**
```json
{
  "partnerId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "balance": 1500.00,
  "updatedAt": "2026-06-11T14:30:00Z"
}
```

### Adicionar créditos

```http
POST /api/v1/partners/{partnerId}/credits
Idempotency-Key: chave-unica-12345678
Content-Type: application/json

{
  "amount": 500.00,
  "description": "Bônus trimestral Q2"
}
```

### Consumir créditos

```http
POST /api/v1/partners/{partnerId}/credits/consume
Idempotency-Key: chave-unica-87654321
Content-Type: application/json

{
  "amount": 100.00,
  "description": "Venda reportada #12345"
}
```

**Resposta 422** — saldo insuficiente.

### Histórico de transações

```http
GET /api/v1/partners/{partnerId}/transactions?page=0&size=20
```

### Modelo de transação

| Campo | Tipo | Descrição |
|---|---|---|
| `id` | UUID | Identificador único |
| `type` | Enum | `CREDITO` ou `DEBITO` |
| `amount` | Decimal | Valor (> 0) |
| `partnerId` | UUID | Parceiro |
| `description` | String | Motivo/descrição |
| `status` | Enum | `PENDENTE`, `CONCLUIDA`, `FALHA` |
| `createdAt` | DateTime | Data/hora criação |
| `updatedAt` | DateTime | Última atualização |
| `failureReason` | String? | Motivo da falha |

---

## Idempotência

Toda operação de crédito/débito **exige** o header:

```
Idempotency-Key: <string 8-100 chars>
```

Comportamento:
- **Mesma chave + mesmo payload** → retorna transação existente (sem duplicar).
- **Mesma chave + payload diferente** → `409 Conflict`.
- **Chave ausente ou inválida** → `400 Bad Request`.

---

## Conciliação

Transações iniciam como `PENDENTE` e são processadas imediatamente. Em caso de falha parcial, o job de conciliação:

1. Busca transações `PENDENTE` com `updatedAt` > 30s atrás.
2. Reprocessa créditos e débitos pendentes.
3. Marca débitos sem saldo como `FALHA`.

Configuração em `application.yml`:

```yaml
app:
  reconciliation:
    interval-ms: 60000
    pending-threshold-seconds: 30
    batch-size: 50
```

---

## Notificações

Transações com valor ≥ **R$ 1.000,00** publicam mensagem JSON na fila RabbitMQ:

- **Exchange:** `creditos.exchange`
- **Routing Key:** `creditos.notifications`
- **Queue:** `creditos.notifications.queue`

Payload exemplo:
```json
{
  "transactionId": "...",
  "partnerId": "...",
  "type": "CREDITO",
  "amount": 1500.00,
  "description": "Bônus trimestral",
  "status": "CONCLUIDA",
  "timestamp": "2026-06-11T14:30:00Z"
}
```

Monitore mensagens em http://localhost:15672 (guest/guest). O consumer interno (`NotificationConsumer`) registra cada mensagem recebida nos logs da aplicação com o prefixo `notification_received`.

---

## Autenticação JWT

Todos os endpoints `/api/v1/partners/**` exigem **Bearer JWT**. Obtenha o token via client credentials:

```http
POST /api/v1/auth/token
Content-Type: application/json

{
  "clientId": "partner-api",
  "clientSecret": "partner-secret"
}
```

**Resposta:**
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresIn": 3600
}
```

Use o token nas requisições:
```
Authorization: Bearer <accessToken>
```

### Clientes configurados (padrão)

| clientId | clientSecret |
|---|---|
| `partner-api` | `partner-secret` |
| `admin-api` | `admin-secret` |

Configure via `application.yml` ou variáveis de ambiente:

```yaml
app:
  security:
    jwt-secret: ${JWT_SECRET:sua-chave-minimo-32-caracteres}
    jwt-expiration-ms: 3600000
    clients:
      partner-api: partner-secret
```

Endpoints públicos (sem token): `/api/v1/auth/token`, `/actuator/health`, Swagger UI.

---

## Métricas Micrometer

Métricas customizadas expostas via Actuator e Prometheus:

| Métrica | Tipo | Tags | Descrição |
|---|---|---|---|
| `creditos.transactions.total` | Counter | `type`, `status` | Total de créditos/débitos processados |
| `creditos.transaction.processing.duration` | Timer | `type` | Latência de processamento (p50, p95, p99) |

Consultas:
- http://localhost:8080/actuator/metrics/creditos.transactions.total
- http://localhost:8080/actuator/prometheus

---

## Consumer RabbitMQ

O `NotificationConsumer` escuta a fila `creditos.notifications.queue` e demonstra a integração assíncrona registrando logs estruturados:

```
notification_received transactionId=... partnerId=... type=CREDITO amount=2000.00 status=CONCLUIDA
```

Isso simula um serviço externo consumindo eventos de transações significativas.

---

## Testes

```bash
./gradlew test
```

### Cobertura principal

| Teste | Cenário |
|---|---|
| `CreditServiceIntegrationTest` | Crédito, débito, saldo insuficiente, idempotência, histórico |
| `CreditControllerIntegrationTest` | Endpoints REST, validações, status HTTP |
| `ReconciliationServiceIntegrationTest` | Conciliação de transações pendentes |
| `AuthControllerIntegrationTest` | Emissão de token JWT |
| `SecurityIntegrationTest` | Proteção de endpoints (401 sem token) |
| `CreditMetricsServiceTest` | Contadores e timers Micrometer |
| `JwtServiceTest` | Geração e validação de JWT |

Perfil de teste usa H2 in-memory e cache local (`application-test.yml`).

---

## Monitoramento

Endpoints Actuator expostos:

- `/actuator/health` — saúde da aplicação e dependências
- `/actuator/metrics` — métricas Micrometer
- `/actuator/prometheus` — formato Prometheus

---

## Exemplos com cURL

Substitua `{PARTNER_ID}` por um UUID válido (ex: `3fa85f64-5717-4562-b3fc-2c963f66afa6`).

```bash
# 1. Obter token JWT
TOKEN=$(curl -s -X POST http://localhost:8080/api/v1/auth/token \
  -H "Content-Type: application/json" \
  -d '{"clientId":"partner-api","clientSecret":"partner-secret"}' | jq -r .accessToken)

# 2. Consultar saldo
curl -s http://localhost:8080/api/v1/partners/{PARTNER_ID}/balance \
  -H "Authorization: Bearer $TOKEN" | jq

# 3. Adicionar créditos
curl -s -X POST http://localhost:8080/api/v1/partners/{PARTNER_ID}/credits \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: demo-credit-001" \
  -d '{"amount": 2000.00, "description": "Crédito inicial"}' | jq

# 4. Consumir créditos
curl -s -X POST http://localhost:8080/api/v1/partners/{PARTNER_ID}/credits/consume \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: demo-debit-001" \
  -d '{"amount": 150.00, "description": "Venda #999"}' | jq

# 5. Histórico
curl -s "http://localhost:8080/api/v1/partners/{PARTNER_ID}/transactions?page=0&size=10" \
  -H "Authorization: Bearer $TOKEN" | jq
```

---

## Estrutura do Projeto

```
src/main/kotlin/com/vpsconsulting/creditos/
├── config/          # OpenAPI, Redis, RabbitMQ
├── controller/      # REST endpoints
├── domain/          # Entidades JPA
├── dto/             # Request/Response objects
├── exception/       # Tratamento global de erros
├── repository/      # Spring Data JPA
└── service/         # Lógica de negócio
```

---

## Licença

MIT — VPS Consulting
