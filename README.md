# ms-audit

Microserviço responsável pelo log de auditoria imutável (append-only) da plataforma **Switchboard**. Consome eventos Kafka de todos os serviços e expõe uma API de consulta com filtros. Parte da [arquitetura de microsserviços](https://github.com/CassioCintra/platform-ops/blob/main/ARCHITECTURE.md).

## Stack

| Componente  | Tecnologia                            |
|-------------|---------------------------------------|
| Runtime     | Java 25                               |
| Framework   | Spring Boot 4.0.6                     |
| Banco       | PostgreSQL 16 (JSONB para payload)    |
| Event Bus   | Kafka 4.0 (KRaft) — consumer only     |
| Auth        | ms-auth (Spring Authorization Server) |
| Migrations  | Flyway                                |
| Testes      | JUnit 5 + Testcontainers              |

## Rodando localmente

### Pré-requisitos

- Java 25
- Docker

### 1. Subir a infraestrutura

```bash
# No repositório platform-ops
docker compose up -d
```

Sobe PostgreSQL (5432), Kafka (9094), ms-auth (9000) e os demais serviços.

### 2. Rodar a aplicação

```bash
./mvnw spring-boot:run
```

A API ficará disponível em:

```
http://localhost:8084/audit/v1
```

Swagger UI disponível em:
- **Direto:** `http://localhost:8084/audit/v1/swagger-ui.html`
- **Via gateway:** `http://localhost:8090/swagger-ui.html` (seletor com todos os serviços)

## API

### Base URL

```
http://localhost:8084/audit/v1
```

Todas as rotas exigem, no header `Authorization: Bearer <token>`, um token de workspace de uma pessoa (claims `workspace_id` e `role`),
obtido por token exchange no ms-auth. Só aparecem os eventos desse workspace: um evento de outro responde 404, e tokens de login ou
de aplicação recebem 403.

Os eventos de convite (`USER_INVITED`) trazem o e-mail de quem foi convidado e só aparecem para ADMIN. Para EDITOR e VIEWER eles ficam
fora da lista e respondem 404 pelo id.

### Endpoints

| Método | Rota            | Descrição                              |
|--------|-----------------|----------------------------------------|
| `GET`  | `/events`       | Lista eventos com filtros + paginação  |
| `GET`  | `/events/{id}`  | Retorna um evento pelo UUID            |

### Parâmetros de filtro — `GET /events`

| Parâmetro    | Tipo         | Descrição                                       |
|--------------|--------------|-------------------------------------------------|
| `source`     | `AuditSource`| `FLAG_EVENT`, `USER_INVITED`, `WORKSPACE_EVENT`, `TOKEN_REVOKED` |
| `action`     | `String`     | ex: `CREATED`, `DELETED`, `INVITED`, `REVOKED`  |
| `actorId`    | `String`     | UUID de quem realizou a ação (o `sub` do token) |
| `resourceId` | `String`     | Identificador do recurso afetado                |
| `from`       | `Instant`    | Início do período (ISO-8601)                    |
| `to`         | `Instant`    | Fim do período (ISO-8601)                       |
| `page`       | `int`        | Número da página (default: 0)                   |
| `size`       | `int`        | Tamanho da página (default: 20)                 |

### Exemplos

**Listar eventos de uma flag**

```
GET /audit/v1/events?source=FLAG_EVENT&resourceId=checkout_v2&size=10
```

**Listar convites de um workspace em um período**

```
GET /audit/v1/events?source=USER_INVITED&from=2026-01-01T00:00:00Z&to=2026-06-01T00:00:00Z
```

**Buscar evento por ID**

```
GET /audit/v1/events/550e8400-e29b-41d4-a716-446655440000
```

**Resposta**

```json
{
  "id": "550e8400-e29b-41d4-a716-446655440000",
  "source": "FLAG_EVENT",
  "action": "CREATED",
  "actorId": "5b1f2f9e-1c7a-4d3e-9b8a-2f6c1d0e4a71",
  "actorName": "Ana Lima",
  "resourceId": "checkout_v2",
  "payload": {
    "flagName": "checkout_v2",
    "serviceName": "billing",
    "type": "ROLLOUT",
    "rollout": 30,
    "enabled": false
  },
  "occurredAt": "2026-06-07T10:30:00Z"
}
```

## Eventos Kafka consumidos

| Tópico          | Source           | `action` gravado          |
|-----------------|------------------|---------------------------|
| `flag.events`   | `FLAG_EVENT`     | `CREATED`, `UPDATED`, `ENABLED`, `DISABLED`, `DELETED` (`TOGGLED` nos antigos) |
| `user.invited`  | `USER_INVITED`   | `INVITED`, `REVOKED`, `RESENT`, `ACCEPTED` |
| `workspace.events` | `WORKSPACE_EVENT` | `WORKSPACE_CREATED`, `MEMBER_ROLE_CHANGED`, `MEMBER_REMOVED`, `APPLICATION_CREATED`, `APPLICATION_REVOKED`, `APPLICATION_SECRET_RENEWED` |

Formato de `workspace.events`; `details` traz o que for próprio da ação, como o papel anterior e o novo:

```json
{
  "eventId": "550e8400-e29b-41d4-a716-446655440000",
  "occurredAt": "2026-12-20T10:00:00Z",
  "correlator": "a1b2c3",
  "workspaceId": "7a1c0e2e-4d5b-4c8e-9f10-2b3c4d5e6f70",
  "action": "MEMBER_ROLE_CHANGED",
  "actorId": "5b1f2f9e-1c7a-4d3e-9b8a-2f6c1d0e4a71",
  "actorName": "Ana Lima",
  "resourceId": "0c9d8e7f-6a5b-4c3d-8e2f-1a0b9c8d7e6f",
  "details": {"memberName": "Bob Reis", "previousRole": "VIEWER", "role": "EDITOR"}
}
```

Todo evento traz `actorName`, o nome de quem fez a ação naquele momento; ele vai para a coluna `actor_name` (migração `V4`) e para a resposta de `GET /events`. Os logs não levam e-mail.

O campo `payload` armazena o evento completo em JSONB para rastreabilidade futura.

Os eventos podem trazer `eventId`, `occurredAt` e `correlator`. Sem `eventId`, o identificador é derivado da posição da mensagem no tópico, então uma reentrega nunca duplica o registro.

| Falha                                   | O que acontece                                                       |
|-----------------------------------------|----------------------------------------------------------------------|
| Banco indisponível                      | Tenta de novo até ele voltar (intervalo de 1s a 30s); a fila espera  |
| Mensagem malformada ou recusada pelo banco | Vai direto para `<tópico>.dlt`, e a fila continua                 |
| Outro erro                              | Repete até 5 vezes e depois vai para `<tópico>.dlt`                  |

## Banco de dados

### Tabela `audit_events`

| Coluna        | Tipo          | Descrição                            |
|---------------|---------------|--------------------------------------|
| `id`          | `UUID`        | PK; é o `eventId` do evento, quando informado                 |
| `workspace_id`| `UUID`        | Workspace do evento; vazio nos antigos que não o informavam, que não aparecem nas consultas |
| `source`      | `VARCHAR(32)` | Origem do evento (`AuditSource`)     |
| `action`      | `VARCHAR(32)` | Ação realizada                       |
| `actor_id`    | `VARCHAR(255)`| Quem realizou a ação                 |
| `resource_id` | `VARCHAR(255)`| Recurso afetado                      |
| `payload`     | `JSONB`       | Evento completo                      |
| `occurred_at` | `TIMESTAMPTZ` | Quando ocorreu (índice DESC)         |
| `correlator`  | `VARCHAR(255)`| Correlator da requisição de origem   |

Índices em `source`, `action`, `actor_id` e `occurred_at DESC` para suportar os filtros da API.

## Arquitetura

Arquitetura hexagonal (ports & adapters):

```
src/main/java/io/github/cassio/ms_audit/
├── domain/
│   ├── audit/          # AuditEvent, AuditSource
│   └── exception/      # AuditEventNotFoundException
├── application/
│   ├── port/in/        # SaveAuditEventUseCase, QueryAuditEventsUseCase
│   ├── port/out/       # AuditEventRepository
│   └── service/        # AuditEventService
└── adapter/
    ├── in/
    │   ├── messaging/  # FlagEventConsumer, UserInvitedEventConsumer, WorkspaceEventConsumer
    │   └── web/        # AuditEventController, SecurityConfig, CorrelatorFilter
    └── out/
        └── persistence/ # AuditEventEntity, AuditEventJpaRepository, AuditEventPersistenceAdapter
```

## No cluster

As variáveis que não são segredo ficam em `k8s/common.env`. Para mudar só um valor, faça o merge na `main` com um commit `chore` (não gera versão) e rode o job `deploy` do Jenkins com o serviço e a versão em branco. Todo deploy, automático ou manual, usa as variáveis da `main` daquele momento. Senhas e secrets vêm dos Secrets do cluster.

## Testes

```bash
# Unitários (sem Docker)
./mvnw test -Dtest="AuditEventServiceTest,AuditEventControllerTest,FlagEventConsumerTest,UserInvitedEventConsumerTest"

# Integração (requer Docker para Testcontainers)
./mvnw test -Dtest="AuditEventPersistenceAdapterTest,MsAuditApplicationTests"

# Gerar spec OpenAPI (requer Docker)
./mvnw test -Dtest=OpenApiSpecGeneratorTest

# Todos
./mvnw verify
```

| Tipo               | Ferramentas                                   | Exemplo                          |
|--------------------|-----------------------------------------------|----------------------------------|
| Web slice          | `@WebMvcTest` + MockMvc                       | `AuditEventControllerTest`       |
| Serviço (unit)     | JUnit 5 + Mockito                             | `AuditEventServiceTest`          |
| Consumer (unit)    | Mockito + `@Spy ObjectMapper`                 | `FlagEventConsumerTest`          |
| Persistência (int) | `@DataJpaTest` + Testcontainers (PostgreSQL)  | `AuditEventPersistenceAdapterTest` |
| Smoke test         | `@SpringBootTest` + Testcontainers            | `MsAuditApplicationTests`        |
| OpenAPI spec       | `@SpringBootTest` + MockMvc + Testcontainers  | `OpenApiSpecGeneratorTest`       |

## Contexto no ecossistema Switchboard

```
Fase 1 — ms-feature-flags          ✅ concluída
Fase 2 — ms-workspace-management   ✅ concluída
Fase 3 — ms-auth                   ✅ concluída
Fase 4 — Spring Cloud Gateway      ✅ concluída
Fase 4.1 — OpenAPI specs + pipelines  ✅ concluída
Fase 4.2 — Dockerfiles             ✅ concluída
Fase 5 — ms-audit                  ✅ este serviço
Fase 6 — Workspace-scoping         ⏳
Fase 7 — Adequação LGPD            ⏳
```

Documentação completa da plataforma: [`platform-ops/docs/architecture`](https://github.com/CassioCintra/platform-ops/blob/main/docs/architecture/README.md)
