# Budgets

Serviço do produto EHS Orçamentos: clientes, orçamentos com itens, aprovação por link público e pipeline kanban.

## Configuração

- Porta: `8383`; banco `budgets` (PostgreSQL, Flyway, `ddl-auto=validate`); registrado no Eureka; RabbitMQ configurado.
- Swagger: `/budgets/swagger-ui/index.html` (via gateway) / docs `/v3/api-docs`.
- Segurança stateless: rotas privadas exigem `X-User-ID` (UUID válido; ausência/inválido → 400/401) injetado pelo gateway; isolamento por tenant com filtro Hibernate `userFilter` + queries `findByIdAndUserId` e `@SQLRestriction` para soft delete. Públicas: `/ping`, `/budgets/public/**`, actuator, Swagger/docs e `/error`.
- Todas as rotas abaixo são internas; pelo gateway recebem o prefixo `/budgets` (ex.: `GET /budgets/budgets` externo).

## Endpoints

### Orçamentos

- `GET /budgets?page=0&size=10&title=&status=` — listagem paginada do usuário.
- `POST /budgets` — cria orçamento em `DRAFT` com `title`, `clientId` (cliente do usuário), `validate` (dias), `description`, `items` (lista não vazia com `name`, `description`, `quantity`, `price`; `subTotal = price * quantity`) e `terms`/`observations` opcionais. Gera `approvalToken` aleatório.
- `GET /budgets/{id}`, `PUT /budgets/{id}`, `DELETE /budgets/{id}` — detalhe, edição completa e exclusão lógica (`DELETED`). `PUT` exige título/descrição/validade/itens; aceita `status`/`kanbanOrder`; rejeita `DELETED` e transições inválidas; adiciona/remove/atualiza itens e ajusta a ordem do kanban; gera `approvalToken` se estiver nulo.
- Status (`BudgetStatus`): `DRAFT`, `SEND` (legado), `WAITING`, `APPROVED`, `WORKING`, `DONE`, `CANCEL`, `DENY`, `DELETED`.
  Transições permitidas: `DRAFT → WAITING/SEND`; `SEND → WAITING/APPROVED/DENY`; `WAITING → APPROVED/DENY`; `APPROVED → WORKING`; `WORKING → DONE`; `CANCEL`/`DELETED` a partir de qualquer estado; estados terminais (`DONE`, `CANCEL`, `DENY`, `DELETED`) não voltam.
- `GET /budgets/public/{token}` — leitura pública do orçamento pelo `approvalToken`, sem JWT. Caminho externo no gateway: `/budgets/budgets/public/{token}`.
- `POST /budgets/public/{token}/decision` — decisão pública `{ "status": "APPROVED" | "DENY" }`, validando a transição; externo `/budgets/budgets/public/{token}/decision`. Também sem JWT e sem filtro de tenant (autenticado pelo token da URL).

### Clientes

- `GET /clients?page=0&size=10&name=&status=`, `POST /clients`, `GET /clients/{id}`, `PUT /clients/{id}`, `DELETE /clients/{id}`.
- Campos: `name` e `phone` obrigatórios, `email` válido, `observations` opcional; status (`ClientStatus`): `NEW`, `WORKING`, `DONE`, `DELETED`.

### Dashboard e saúde

- `GET /dashboard` — `totalClients`, `pendingServices` (orçamentos `APPROVED`), `workingServices` (`WORKING`), `totalReceived` (soma dos itens de orçamentos `DONE`) e até 5 serviços recentes por criação.
- `GET /dashboard/kanban` — colunas `news` (`APPROVED`), `working` (`WORKING`) e `done` (`DONE`), ordenadas por `kanbanOrder`.
- `GET /ping`.

## DTO de resposta

`BudgetResponseDTO`: `id`, `title`, `description`, `terms`, `status`, `observations`, `validate`, `createdDate`, `clientName`, `client` (id), `approvalToken`, `items`, `total`.

## Limitações conhecidas

- O link público (`approvalToken`) não expira nem rotaciona e não há rate limit específico nas rotas públicas.
- `ClientProducer`, `broker.queue.email.name=default.email` e `server.url=http://localhost:4001` são configuração legada não usada pelo fluxo atual.

## Banco e testes

Banco `budgets` com migrações Flyway. Testes:

```bash
mvn -pl budgets -am test
```
