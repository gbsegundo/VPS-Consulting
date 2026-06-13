# Gestão de Pedidos B2B

Microserviço REST para gestão de pedidos comerciais B2B, desenvolvido como solução para cenários de **alta concorrência**, com controle de crédito por parceiro e notificações assíncronas de mudança de status.

> **Documentação completa para avaliação:** consulte o [Panorama do Projeto](PANORAMA_PROJETO.md) com visão funcional, técnica, fluxos de negócio, testes e conclusões para o cliente.

## Stack Tecnológica

| Tecnologia | Versão | Motivo da escolha |
|---|---|---|
| Java | 21 | LTS com Virtual Threads habilitadas para alta throughput |
| Spring Boot | 3.3.5 | Ecossistema maduro, produtividade e observabilidade |
| PostgreSQL | 16 | ACID, locks pessimistas/otimistas para crédito concorrente |
| Flyway | - | Versionamento e reprodutibilidade do schema |
| SpringDoc OpenAPI | 2.6 | Documentação interativa da API |
| Testcontainers | 1.20 | Testes de integração com banco real |
| Docker | - | Containerização e execução com um comando |

## Decisões Técnicas

### Banco de Dados: PostgreSQL

Optei por **PostgreSQL** em vez de MongoDB porque o domínio exige **transações ACID** — especialmente no fluxo de crédito (validar → debitar → restaurar). Relacionamentos entre pedidos e itens também se beneficiam de um modelo relacional.

### Alta Concorrência

- **Lock pessimista (`PESSIMISTIC_WRITE`)** em validação, débito e restauração de crédito, evitando race conditions quando múltiplos pedidos são criados ou aprovados simultaneamente para o mesmo parceiro.
- **Optimistic locking (`@Version`)** nas entidades `Order` e `Partner` como segunda camada de proteção.
- **Virtual Threads (Java 21)** habilitadas via `spring.threads.virtual.enabled=true` para alta throughput de requisições I/O-bound.
- **Connection pool HikariCP** configurado (max 20 conexões) para suportar carga elevada.
- **Batch inserts** habilitados no Hibernate para performance em gravação de itens.
- **API stateless** — permite escalar horizontalmente com múltiplas réplicas atrás de load balancer.

### Escalabilidade e Performance

- **Open Session In View desabilitado** (`spring.jpa.open-in-view=false`) — evita queries lazy fora de transação e reduz latência.
- **HikariCP leak detection** (60s) — identifica vazamento de conexões sob carga.
- **Actuator + Prometheus** — métricas para monitoramento e auto-scaling.
- **Healthchecks no Docker Compose** — startup ordenado e readiness para load balancers.
- **Índices no PostgreSQL** — consultas por status, período e parceiro otimizadas.

### Sistema de Crédito

| Evento | Comportamento |
|---|---|
| Criação do pedido | Valida crédito disponível com lock pessimista (`limite - usado >= valor`) |
| Aprovação (`PENDENTE → APROVADO`) | Debita o valor do crédito do parceiro (lock pessimista) |
| Cancelamento (após aprovação) | Restaura o crédito debitado (lock pessimista) |

### Máquina de Estados do Pedido

```
PENDENTE → APROVADO → EM_PROCESSAMENTO → ENVIADO → ENTREGUE
    ↓           ↓              ↓              ↓
CANCELADO   CANCELADO      CANCELADO      CANCELADO
```

Transições inválidas retornam HTTP `409 Conflict`.

### Notificações (Simulação de Mensageria)

Mudanças de status disparam eventos assíncronos via `OrderNotificationPublisher`, que serializa o payload em JSON e registra em log estruturado simulando publicação em tópico Kafka/RabbitMQ. Em produção, basta substituir o publisher por `KafkaTemplate` ou `RabbitTemplate`.

### Logs Estruturados

Logs em formato JSON (Logstash encoder) com campos `orderId`, `partnerId` e `service` no MDC, facilitando correlação em ferramentas como ELK, Grafana Loki ou Datadog.

## Configuração do PostgreSQL

Na **primeira execução**, a aplicação cria automaticamente:

- Usuário da aplicação: **`gestao_pedidos`** / senha **`gestao_pedidos`**
- Banco de dados: **`gestao_pedidos`**
- Permissões necessárias para o Flyway e a API

A conexão da aplicação usa esse usuário dedicado (não o superusuário `postgres`).

### Credenciais da aplicação

| Variável | Default | Descrição |
|---|---|---|
| `DB_HOST` | `localhost` | Host do PostgreSQL |
| `DB_PORT` | `5432` | Porta |
| `DB_NAME` | `gestao_pedidos` | Nome do banco |
| `DB_USER` | `gestao_pedidos` | Usuário criado e usado pela aplicação |
| `DB_PASSWORD` | `gestao_pedidos` | Senha do usuário da aplicação |

### Credenciais administrativas (somente bootstrap na 1ª execução)

Para criar usuário e banco, a aplicação conecta temporariamente como administrador:

| Variável | Default local | Descrição |
|---|---|---|
| `DB_ADMIN_USER` | `postgres` | Superusuário do PostgreSQL |
| `DB_ADMIN_PASSWORD` | `123456` | Senha do administrador |

> **Importante:** ajuste `DB_ADMIN_PASSWORD` conforme o PostgreSQL do seu ambiente. Sem isso, o bootstrap falha antes do Flyway.

**Linux/macOS (bash) — PostgreSQL local ou container:**
```bash
export DB_ADMIN_PASSWORD=postgres   # senha do usuário postgres no seu ambiente
mvn spring-boot:run
```

**Windows (PowerShell):**
```powershell
$env:DB_ADMIN_PASSWORD = "postgres"
mvn spring-boot:run
```

**Docker Compose** (`docker compose up --build`): admin `postgres`/`postgres` e app `gestao_pedidos`/`gestao_pedidos` já estão configurados no `docker-compose.yml`.

Para personalizar usuário/senha da aplicação, altere `DB_USER` e `DB_PASSWORD` (o bootstrap criará o usuário informado na primeira execução).

## Execução Rápida (Docker)

**Pré-requisito:** Docker e Docker Compose instalados.

```bash
docker compose up --build
```

Aguarde os healthchecks. A aplicação estará disponível em:

| Recurso | URL |
|---|---|
| API | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI JSON | http://localhost:8080/api-docs |
| Health Check | http://localhost:8080/actuator/health |

Para parar:

```bash
docker compose down
```

Para remover volumes (dados do banco):

```bash
docker compose down -v
```

## Execução Local (sem Docker)

**Pré-requisitos:** Java 21, Maven 3.9+, PostgreSQL 16 em execução.

1. Suba apenas o PostgreSQL (opcional — se já tiver PostgreSQL local, pule este passo):
```bash
docker compose up postgres -d
```

2. Informe a senha do administrador PostgreSQL (veja [Configuração do PostgreSQL](#configuração-do-postgresql)):
```bash
export DB_ADMIN_PASSWORD=postgres
```

> Se usar `docker compose up postgres -d`, a senha do admin no container é `postgres`. A aplicação conectará como **`gestao_pedidos` / `gestao_pedidos`** (criado automaticamente).

3. Execute:
```bash
mvn spring-boot:run
```

Na **primeira execução**, a aplicação cria automaticamente o usuário `gestao_pedidos`, o banco `gestao_pedidos` e aplica as migrations via Flyway.

**Se ainda aparecer erro de banco ou autenticação:**
1. Confirme que o PostgreSQL está rodando
2. Ajuste `DB_ADMIN_PASSWORD` para a senha do usuário `postgres` do seu ambiente
3. Recompile: `mvn clean compile`

Para desabilitar a criação automática: `app.database.auto-create=false`.

## Testes

```bash
mvn clean verify
```

Os testes de integração usam **Testcontainers** (requer Docker em execução) para subir um PostgreSQL efêmero.

**Resultado atual:** 69 testes automatizados — 100% de aprovação.

| Camada | Testes | Tipo |
|---|---|---|
| `OrderIntegrationTest` | 6 | Integração (Testcontainers + MockMvc) |
| `OrderServiceTest` | 18 | Unitário (Mockito) |
| `PartnerCreditServiceTest` | 9 | Unitário (Mockito) |
| `GlobalExceptionHandlerTest` | 11 | WebMvcTest |
| `OrderStatusTransitionValidatorTest` | 7 | Unitário |
| `OrderNotificationPublisherTest` | 3 | Unitário |
| `PartnerTest` / `OrderItemTest` / `OrderTest` | 15 | Unitário (entidades JPA) |

### Cobertura de código (JaCoCo)

O build falha se a cobertura ficar abaixo de **100%** nas classes de negócio e entidades JPA (services, controllers, exceptions, config, notification, `domain.model`).

Relatório HTML gerado em: `target/site/jacoco/index.html`

Classes excluídas da meta de cobertura (boilerplate): `GestaoPedidosApplication`, DTOs e enums.

Cobertura principal:
- Validação de transições de status
- Fluxo de criação/aprovação/cancelamento com crédito
- Rejeição por crédito insuficiente
- Endpoints REST end-to-end

## API — Endpoints

### Pedidos

| Método | Endpoint | Descrição |
|---|---|---|
| `POST` | `/api/v1/orders` | Cadastrar pedido |
| `GET` | `/api/v1/orders/{id}` | Consultar por ID |
| `GET` | `/api/v1/orders?status=PENDENTE` | Consultar por status |
| `GET` | `/api/v1/orders?startDate=...&endDate=...` | Consultar por período (ISO-8601) |
| `PATCH` | `/api/v1/orders/{id}/status` | Atualizar status |
| `POST` | `/api/v1/orders/{id}/cancel` | Cancelar pedido |

### Parceiros

| Método | Endpoint | Descrição |
|---|---|---|
| `GET` | `/api/v1/partners/{id}` | Consultar parceiro e crédito |

## Exemplos de Uso

### Criar pedido

```bash
curl -X POST http://localhost:8080/api/v1/orders \
  -H "Content-Type: application/json" \
  -d '{
    "partnerId": "11111111-1111-1111-1111-111111111111",
    "items": [
      {"product": "Notebook Pro 15", "quantity": 2, "unitPrice": 3500.00}
    ]
  }'
```

### Aprovar pedido

```bash
curl -X PATCH http://localhost:8080/api/v1/orders/{orderId}/status \
  -H "Content-Type: application/json" \
  -d '{"status": "APROVADO"}'
```

### Consultar por status

```bash
curl "http://localhost:8080/api/v1/orders?status=PENDENTE"
```

### Cancelar pedido

```bash
curl -X POST http://localhost:8080/api/v1/orders/{orderId}/cancel
```

## Parceiros de Demonstração (seed)

| ID | Nome | Limite | Usado | Disponível |
|---|---|---|---|---|
| `11111111-1111-1111-1111-111111111111` | Parceiro Alpha Ltda | R$ 50.000 | R$ 0 | R$ 50.000 |
| `22222222-2222-2222-2222-222222222222` | Parceiro Beta SA | R$ 25.000 | R$ 5.000 | R$ 20.000 |
| `33333333-3333-3333-3333-333333333333` | Parceiro Gamma ME | R$ 10.000 | R$ 9.500 | R$ 500 |

## Estrutura do Projeto

```
src/main/java/com/vps/gestaopedidos/
├── config/           # OpenAPI, thread pool assíncrono
├── controller/       # REST controllers
├── domain/           # Entidades JPA e enums
├── dto/              # Request/Response records
├── exception/        # Tratamento global de erros
├── mapper/           # Conversão entidade ↔ DTO
├── notification/     # Publicador de eventos (simula mensageria)
├── repository/       # Spring Data JPA
└── service/          # Regras de negócio
```

## Tratamento de Erros

| HTTP | Situação |
|---|---|
| 400 | Validação de entrada / regra de negócio |
| 404 | Pedido ou parceiro não encontrado |
| 409 | Transição de status inválida / conflito de concorrência |
| 422 | Crédito insuficiente |
| 500 | Erro interno (sem exposição de stack trace) |

## Features Extras

- **Actuator** com endpoints de health, metrics e prometheus
- **Consulta de parceiros** com crédito disponível em tempo real
- **Restauração automática de crédito** no cancelamento pós-aprovação
- **Healthchecks** no Docker Compose para startup ordenado
- **Multi-stage Dockerfile** com imagem JRE Alpine enxuta (~200MB)

## Evoluções Sugeridas

- Integração real com Apache Kafka ou RabbitMQ
- Autenticação OAuth2/JWT por parceiro
- Rate limiting por API Gateway
- Cache Redis para consultas frequentes
- Paginação nas listagens de pedidos
- Reserva de crédito na criação (hold) em vez de apenas validação

## Licença

Projeto desenvolvido para fins de avaliação técnica — VPS Consulting.
