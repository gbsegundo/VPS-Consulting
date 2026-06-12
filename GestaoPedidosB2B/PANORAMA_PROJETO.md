# Gestão de Pedidos B2B — Panorama Completo para Avaliação

Microserviço REST para gestão de pedidos comerciais B2B, com controle de crédito por parceiro, notificações assíncronas e foco em **alta concorrência**, **escalabilidade** e **qualidade de software**.

---

## 1. Visão Geral

| Aspecto | Detalhe |
|---|---|
| **Objetivo** | Receber, processar e gerenciar pedidos de parceiros comerciais |
| **Tipo de entrega** | API REST (sem interface gráfica) |
| **Execução** | Um comando: `docker compose up --build` |
| **Documentação** | README + Swagger/OpenAPI interativo |
| **Qualidade** | 69 testes automatizados, 100% de aprovação, cobertura JaCoCo em 100% |

---

## 2. Atendimento aos Requisitos do Desafio

| # | Requisito | Status | Como foi entregue |
|---|---|---|---|
| 1 | API REST de pedidos | ✅ | 6 endpoints de pedidos + 1 de parceiros |
| 2 | Modelo completo do pedido | ✅ | ID, parceiro, itens, total, status, datas |
| 3 | Sistema de créditos | ✅ | Validação com lock na criação, débito na aprovação, restauração no cancelamento |
| 4 | Notificações de status | ✅ | Eventos assíncronos simulando mensageria (Kafka/RabbitMQ) |
| — | Java 21 + Spring Boot + Maven | ✅ | Spring Boot 3.3.5, Java 21 |
| — | Banco de dados | ✅ | PostgreSQL 16 |
| — | Swagger/OpenAPI | ✅ | SpringDoc em `/swagger-ui.html` |
| — | Docker + docker-compose | ✅ | Multi-stage build, healthchecks |
| — | Testes automatizados | ✅ | 69 testes (unitários, integração, WebMvcTest) |
| — | README detalhado | ✅ | Instruções, decisões técnicas, exemplos curl |

---

## 3. Visão Funcional — O Que o Sistema Faz

### 3.1 Atores e Conceitos

- **Parceiro comercial (B2B):** empresa que realiza pedidos, com limite de crédito configurável.
- **Pedido:** conjunto de itens com valor total e ciclo de vida por status.
- **Item:** produto, quantidade e preço unitário (subtotal calculado automaticamente).

### 3.2 Ciclo de Vida do Pedido

```
PENDENTE → APROVADO → EM_PROCESSAMENTO → ENVIADO → ENTREGUE
    ↓           ↓              ↓              ↓
CANCELADO   CANCELADO      CANCELADO      CANCELADO
```

- Transições inválidas são rejeitadas (ex.: `PENDENTE → ENVIADO`).
- Pedido **entregue** não pode ser cancelado.
- Pedido **já cancelado** não pode ser cancelado novamente.

### 3.3 Sistema de Crédito

| Momento | Ação |
|---|---|
| **Criação do pedido** | Verifica crédito disponível com **lock pessimista** (`limite − usado ≥ valor do pedido`) |
| **Aprovação** (`PENDENTE → APROVADO`) | Debita o valor do crédito do parceiro com **lock pessimista** |
| **Cancelamento após aprovação** | Restaura o crédito debitado com **lock pessimista** |
| **Cancelamento antes da aprovação** | Nenhum débito ocorreu; crédito permanece inalterado |

### 3.4 Notificações (Simulação de Mensageria)

Toda mudança de status gera um evento assíncrono:

| Momento | Evento |
|---|---|
| Criação | `null → PENDENTE` |
| Atualização de status | ex.: `PENDENTE → APROVADO` |
| Cancelamento | ex.: `APROVADO → CANCELADO` |

O evento inclui: ID do pedido, ID do parceiro, status anterior/novo, valor total e timestamp. Em produção, o publicador pode ser trocado por Kafka ou RabbitMQ sem alterar o restante do sistema.

**Componentes:**

- `OrderStatusChangedEvent` — record com payload estruturado
- `OrderNotificationPublisher` — publicação `@Async` com serialização JSON
- Configuração via `app.notification.topic` e `app.notification.enabled`
- Log estruturado: `NOTIFICATION_PUBLISHED topic=... transition=... payload=...`

### 3.5 Parceiros de Demonstração (Dados Iniciais)

| Parceiro | ID | Limite | Usado | Disponível |
|---|---|---|---|---|
| Alpha Ltda | `11111111-1111-1111-1111-111111111111` | R$ 50.000 | R$ 0 | R$ 50.000 |
| Beta SA | `22222222-2222-2222-2222-222222222222` | R$ 25.000 | R$ 5.000 | R$ 20.000 |
| Gamma ME | `33333333-3333-3333-3333-333333333333` | R$ 10.000 | R$ 9.500 | R$ 500 |

---

## 4. API REST — Referência Funcional

### 4.1 Pedidos (`/api/v1/orders`)

| Método | Endpoint | Descrição | Respostas relevantes |
|---|---|---|---|
| `POST` | `/orders` | Cadastrar pedido | `201` criado / `422` crédito insuficiente |
| `GET` | `/orders/{id}` | Consultar por ID | `200` / `404` |
| `GET` | `/orders?status=...` | Filtrar por status | `200` |
| `GET` | `/orders?startDate=...&endDate=...` | Filtrar por período (ISO-8601) | `200` / `400` período inválido |
| `PATCH` | `/orders/{id}/status` | Atualizar status | `200` / `409` transição inválida |
| `POST` | `/orders/{id}/cancel` | Cancelar pedido | `200` / `409` regras de cancelamento |

### 4.2 Parceiros (`/api/v1/partners`)

| Método | Endpoint | Descrição |
|---|---|---|
| `GET` | `/partners/{id}` | Consultar parceiro, limite, usado e disponível |

### 4.3 Modelo de Resposta do Pedido

```json
{
  "id": "uuid",
  "partnerId": "uuid",
  "items": [
    {
      "id": "uuid",
      "product": "Notebook Pro 15",
      "quantity": 2,
      "unitPrice": 3500.00,
      "subtotal": 7000.00
    }
  ],
  "totalValue": 7000.00,
  "status": "PENDENTE",
  "createdAt": "2025-06-11T12:00:00Z",
  "updatedAt": "2025-06-11T12:00:00Z"
}
```

### 4.4 Tratamento de Erros Padronizado

Todas as falhas retornam JSON estruturado (`timestamp`, `status`, `error`, `message`, `path`):

| HTTP | Situação |
|---|---|
| **400** | Validação de entrada, filtros ausentes, período inválido |
| **404** | Pedido ou parceiro não encontrado |
| **409** | Transição de status inválida, conflito de concorrência |
| **422** | Crédito insuficiente |
| **500** | Erro interno (sem exposição de stack trace) |

### 4.5 Exemplos de Uso (curl)

**Criar pedido:**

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

**Aprovar pedido:**

```bash
curl -X PATCH http://localhost:8080/api/v1/orders/{orderId}/status \
  -H "Content-Type: application/json" \
  -d '{"status": "APROVADO"}'
```

**Consultar por status:**

```bash
curl "http://localhost:8080/api/v1/orders?status=PENDENTE"
```

**Cancelar pedido:**

```bash
curl -X POST http://localhost:8080/api/v1/orders/{orderId}/cancel
```

---

## 5. Visão Técnica — Arquitetura e Decisões

### 5.1 Stack Tecnológica

| Camada | Tecnologia | Versão |
|---|---|---|
| Linguagem | Java | 21 (LTS) |
| Framework | Spring Boot | 3.3.5 |
| Build | Maven | 3.9+ |
| Banco | PostgreSQL | 16 |
| Migrations | Flyway | Automático |
| Documentação API | SpringDoc OpenAPI | 2.6 |
| Testes de integração | Testcontainers | 1.20 |
| Containerização | Docker + Compose | Multi-stage |
| Logs | Logstash Encoder | JSON estruturado |
| Cobertura | JaCoCo | Gate 100% no build |
| Observabilidade | Spring Actuator | health, metrics, prometheus |

### 5.2 Por Que PostgreSQL (e Não MongoDB)

O domínio exige **transações ACID** no fluxo de crédito (validar → debitar → restaurar). Relacionamentos pedido ↔ itens e controle concorrente de saldo se beneficiam de modelo relacional, locks e constraints no banco.

### 5.3 Arquitetura em Camadas

```
src/main/java/com/vps/gestaopedidos/
├── controller/       → REST (OrderController, PartnerController)
├── service/          → Regras de negócio
├── repository/       → Spring Data JPA
├── domain/           → Entidades JPA + enums
├── dto/              → Request/Response (records)
├── mapper/           → Conversão entidade ↔ DTO
├── notification/     → Eventos e publicador assíncrono
├── exception/        → Exceções + handler global
└── config/           → OpenAPI, thread pool assíncrono
```

**26 classes Java** no código principal, organizadas com separação clara de responsabilidades.

### 5.4 Modelo de Dados (PostgreSQL)

| Tabela | Propósito |
|---|---|
| `partners` | Parceiros, limite e crédito usado |
| `orders` | Pedidos, status, valor total, versionamento |
| `order_items` | Itens vinculados ao pedido (cascade delete) |

**Índices** em `partner_id`, `status`, `created_at` e compostos para consultas frequentes.

**Constraints:** crédito usado ≤ limite; quantidades e preços positivos.

### 5.5 Estratégias para Alta Concorrência, Escalabilidade e Performance

| Mecanismo | Onde | Objetivo |
|---|---|---|
| Lock pessimista (`PESSIMISTIC_WRITE`) | Validação, débito e restauração de crédito | Evitar race condition no saldo e na criação simultânea de pedidos |
| Optimistic locking (`@Version`) | `Order` e `Partner` | Detectar conflitos simultâneos (HTTP 409) |
| Virtual Threads (Java 21) | `spring.threads.virtual.enabled=true` | Alta throughput de requisições I/O-bound |
| HikariCP (pool 20 conexões) | Datasource | Reuso eficiente de conexões sob carga |
| HikariCP leak detection (60s) | Datasource | Detectar vazamento de conexões |
| Batch inserts Hibernate | Gravação de itens | Performance em pedidos com muitos itens |
| Open Session In View desabilitado | JPA | Evitar queries lazy fora de transação |
| Publicação `@Async` | Notificações | Não bloquear a thread da requisição HTTP |
| API stateless | Arquitetura REST | Escalar horizontalmente com múltiplas réplicas |
| Índices PostgreSQL | `status`, `created_at`, `partner_id` | Consultas filtradas performáticas |
| Actuator + Prometheus | Observabilidade | Métricas para monitoramento e auto-scaling |

### 5.6 Observabilidade e Logs

- Logs em **JSON** (Logstash encoder) via `logback-spring.xml`
- Campos de correlação no MDC: `orderId`, `partnerId`, `service`
- Actuator: `/actuator/health`, `/actuator/metrics`, `/actuator/prometheus`
- Healthchecks no Docker Compose para subida ordenada (PostgreSQL → App)

---

## 6. Fluxos de Negócio Principais

### 6.1 Criar Pedido

1. Cliente envia `POST /api/v1/orders` com parceiro e itens.
2. Sistema calcula valor total.
3. Valida crédito disponível do parceiro **com lock pessimista**.
4. Persiste pedido com status `PENDENTE`.
5. Publica evento de notificação (`null → PENDENTE`).
6. Retorna `201 Created`.

### 6.2 Aprovar Pedido

1. Cliente envia `PATCH /orders/{id}/status` com `"status": "APROVADO"`.
2. Sistema valida transição `PENDENTE → APROVADO`.
3. Debita crédito do parceiro (com lock pessimista).
4. Atualiza status e publica evento.
5. Retorna pedido atualizado.

### 6.3 Cancelar Pedido Aprovado

1. Cliente envia `POST /orders/{id}/cancel`.
2. Sistema valida que o pedido pode ser cancelado.
3. Restaura crédito se já foi debitado.
4. Atualiza status para `CANCELADO` e publica evento.

---

## 7. Infraestrutura e Execução

### 7.1 Docker Compose

Dois serviços orquestrados:

| Serviço | Imagem | Porta | Função |
|---|---|---|---|
| `postgres` | postgres:16-alpine | 5432 | Banco persistente |
| `app` | Build local (Dockerfile multi-stage) | 8080 | Microserviço Spring Boot |

- App só sobe após PostgreSQL saudável.
- Volume persistente para dados do banco.
- Imagem enxuta (~200 MB) com JRE Alpine.

### 7.2 URLs Após Subir

| Recurso | URL |
|---|---|
| API | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI JSON | http://localhost:8080/api-docs |
| Health | http://localhost:8080/actuator/health |

### 7.3 Comandos

```bash
# Subir tudo
docker compose up --build

# Parar
docker compose down

# Remover volumes (dados do banco)
docker compose down -v

# Testes + cobertura
mvn clean verify

# Execução local (sem Docker)
mvn spring-boot:run
```

---

## 8. Qualidade de Software e Testes

### 8.1 Suíte de Testes — 69 Testes, 100% Aprovação

| Suíte | Qtd | Tipo | O que valida |
|---|---|---|---|
| `OrderIntegrationTest` | 6 | Integração (Testcontainers) | Fluxos end-to-end com PostgreSQL real |
| `OrderServiceTest` | 18 | Unitário | Regras de negócio de pedidos |
| `PartnerCreditServiceTest` | 9 | Unitário | Crédito, débito, restauração |
| `GlobalExceptionHandlerTest` | 11 | WebMvcTest | Respostas HTTP de erro |
| `OrderStatusTransitionValidatorTest` | 7 | Unitário | Máquina de estados |
| `OrderNotificationPublisherTest` | 3 | Unitário | Publicação de eventos |
| `OrderTest` / `PartnerTest` / `OrderItemTest` | 15 | Unitário | Entidades JPA |

### 8.2 Cobertura de Código (JaCoCo)

- **100% linhas e branches** em services, controllers, exceptions, notification, config e entidades JPA.
- Build falha se a cobertura cair abaixo de 100%.
- Relatório HTML: `target/site/jacoco/index.html`
- Excluídos da meta: `GestaoPedidosApplication`, DTOs e enums.

### 8.3 Cenários Cobertos nos Testes

- Fluxo completo: criar → aprovar → consultar
- Rejeição por crédito insuficiente
- Cancelamento com restauração de crédito
- Consultas por status, período, ID
- Transições inválidas de status
- Erros HTTP padronizados (400, 404, 409, 422, 500)
- Conflito de concorrência (optimistic lock)
- Notificações habilitadas, desabilitadas e falha de serialização
- Lifecycle callbacks das entidades JPA (`@PrePersist`, `@PreUpdate`)

---

## 9. Diferenciais Além do Mínimo Exigido

| Feature | Benefício para o cliente |
|---|---|
| Consulta de parceiros com crédito em tempo real | Visibilidade do limite disponível |
| Restauração automática de crédito no cancelamento | Consistência financeira |
| Logs estruturados JSON | Integração com ELK, Loki, Datadog |
| Actuator + Prometheus | Monitoramento em produção |
| JaCoCo com gate 100% | Qualidade mensurável e regressão detectada cedo |
| Seed de parceiros | Demonstração imediata sem setup manual |
| Documentação OpenAPI interativa | Avaliação funcional sem ler código |
| Thread pool dedicado para notificações | Performance sob carga |
| Virtual Threads habilitadas (Java 21) | Alta throughput por instância |
| Multi-stage Dockerfile | Imagem otimizada para deploy |

---

## 10. Limitações Atuais e Evoluções Naturais

| Limitação atual | Evolução sugerida |
|---|---|
| Notificações simuladas (log, não broker real) | Integrar Kafka ou RabbitMQ |
| Sem autenticação/autorização | OAuth2/JWT por parceiro |
| Validação de crédito na criação (sem reserva/hold) | Reservar crédito ao criar, debitar ao aprovar |
| Sem rate limiting | API Gateway ou bucket4j |
| Sem cache | Redis para consultas frequentes |
| Sem paginação nas listagens | `Pageable` nos endpoints GET |

---

## 11. Conclusão para Avaliação

O projeto entrega um **microserviço B2B completo e executável**, alinhado funcional e tecnicamente ao desafio:

- **Funcionalmente:** gestão de pedidos, crédito por parceiro, máquina de estados, notificações e API documentada.
- **Tecnicamente:** stack moderna (Java 21, Spring Boot 3), PostgreSQL com ACID, concorrência tratada, containerização, logs estruturados e 69 testes com cobertura 100%.
- **Operacionalmente:** sobe com um comando, healthchecks, Swagger para testes manuais e README com exemplos prontos.

É uma base sólida para evolução em produção, com pontos de extensão claros (mensageria real, segurança, cache) sem necessidade de refatoração estrutural.

---

*Documento gerado para avaliação técnica e funcional — VPS Consulting.*
