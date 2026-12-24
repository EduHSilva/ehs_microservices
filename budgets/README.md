# Budgets

Serviço do produto EHS Orçamentos: clientes, orçamentos com itens, aprovação por link público, pipeline kanban e cobrança por **link de pagamento Stripe** (orquestrada pelo `budgets`).

## Configuração

- Porta: `8383`; banco `budgets` (PostgreSQL, Flyway, `ddl-auto=validate`); registrado no Eureka; RabbitMQ configurado.
- Swagger: `/budgets/swagger-ui/index.html` (via gateway) / docs `/v3/api-docs`.
- Segurança stateless: rotas privadas exigem `X-User-ID` (UUID válido; ausência/inválido → 400/401) injetado pelo gateway; isolamento por tenant com filtro Hibernate `userFilter` + queries `findByIdAndUserId` e `@SQLRestriction` para soft delete. Públicas: `/ping`, `/budgets/public/**`, actuator, Swagger/docs e `/error`. Rotas `/internal/**` não passam pelo gateway e exigem `X-Internal-Token` igual a `INTERNAL_TOKEN` (comparação em tempo constante; ausente/errado/blank → 403).
- Todas as rotas abaixo são internas; pelo gateway recebem o prefixo `/budgets` (ex.: `GET /budgets/budgets` externo).
- Link público: expira em `approvalTokenExpiresAt` (`validate` dias a partir da geração/regeneração do token; se `validate <= 0`, usa `BUDGETS_PUBLIC_LINK_TTL_DAYS`, padrão `30`). Rotas públicas (`/budgets/public/**`) têm rate limit por IP de `BUDGETS_PUBLIC_RATE_LIMIT_PER_MINUTE` req/min (padrão `60`; `<= 0` desliga), janela fixa de 1 min, IP por `X-Forwarded-For` (primeiro valor) ou `remoteAddr`; excedente → **429** com `Retry-After: 60`. Regenerar o token invalida o link anterior.

## Endpoints

### Orçamentos

- `GET /budgets?page=0&size=10&title=&status=&paymentStatus=` — listagem paginada do usuário; filtros opcionais por título, status do orçamento e status de pagamento (`NONE`/`PENDING`/`PAID`/`CANCELED`/`EXPIRED`; valor inválido → 400).
- `POST /budgets` — cria orçamento em `DRAFT` com `title`, `clientId` (cliente do usuário), `validate` (dias), `description`, `items` (lista não vazia com `name`, `description`, `quantity`, `price`; `subTotal = price * quantity`) e `terms`/`observations` opcionais. Gera `approvalToken` aleatório e `approvalTokenExpiresAt`.
- `GET /budgets/{id}`, `PUT /budgets/{id}`, `DELETE /budgets/{id}` — detalhe, edição completa e exclusão lógica (`DELETED`). `PUT` exige título/descrição/validade/itens; aceita `status`/`kanbanOrder`; rejeita `DELETED` e transições inválidas; adiciona/remove/atualiza itens e ajusta a ordem do kanban; gera `approvalToken` se estiver nulo ou preenche a expiração se estiver ausente; quando `validate` muda, recalcula `approvalTokenExpiresAt` a partir do instante da edição.
- `POST /budgets/{id}/approval-token/regenerate` — privado, dono do orçamento (externo `/budgets/budgets/{id}/approval-token/regenerate`). Gera novo `approvalToken` e nova expiração (`validate` dias a partir de agora), invalidando o link público anterior; devolve o DTO atualizado.
- Status (`BudgetStatus`): `DRAFT`, `SEND` (legado), `WAITING`, `APPROVED`, `WORKING`, `DONE`, `CANCEL`, `DENY`, `DELETED`.
  Transições permitidas: `DRAFT → WAITING/SEND`; `SEND → WAITING/APPROVED/DENY`; `WAITING → APPROVED/DENY`; `APPROVED → WORKING`; `WORKING → DONE`; `CANCEL`/`DELETED` a partir de qualquer estado; estados terminais (`DONE`, `CANCEL`, `DENY`, `DELETED`) não voltam.
- `GET /budgets/public/{token}` — leitura pública do orçamento pelo `approvalToken`, sem JWT. Caminho externo no gateway: `/budgets/budgets/public/{token}`. Link expirado → **410** (`Link público expirado`); token inexistente → 404.
- `POST /budgets/public/{token}/decision` — decisão pública `{ "status": "APPROVED" | "DENY" }`, validando a transição; externo `/budgets/budgets/public/{token}/decision`. Também sem JWT e sem filtro de tenant (autenticado pelo token da URL); link expirado → **410**, pelos mesmos critérios da leitura.
- `POST /budgets/{id}/payment-link` — privado, dono do orçamento (`findByIdAndUserId`; inexistente/de outro usuário → 404; externo `/budgets/budgets/{id}/payment-link`). Gera/reaproveita o link de pagamento Stripe do orçamento:
  - Elegível apenas em `APPROVED` ou `WORKING` (demais status → 409); orçamento já `PAID` → 409.
  - O valor é o total do orçamento (mesmo cálculo do `BudgetResponseDTO`), convertido de reais para centavos com `HALF_UP`; total nulo/zero/negativo → 400.
  - Se `paymentStatus=PENDING` e já existe `paymentUrl`, devolve o DTO atual sem chamar o `payments` (idempotente). Se houver link `PAID` no `payments` → 409.
  - Chama o `payments` em `POST {PAYMENTS_SERVICE_URL}/internal/payment-links` com `X-Internal-Token`, enviando orçamento, usuário, `approvalToken`, nome/e-mail do cliente, valor em centavos, `BRL`, descrição (título) e `returnUrl` = URL pública da página de aprovação (`SERVER_URL` + `BUDGETS_APPROVAL_PATH` + token).
  - Persiste `payment_url`, `payment_status=PENDING`, `payment_link_id` e `payment_amount_cents` e devolve o DTO atualizado.
  - Falha de configuração/indisponibilidade do `payments` → 503; erro do `payments`/resposta inválida → 502, sem vazar detalhes internos.

### Callback interno de pagamento

- `POST /internal/budgets/payment-status` (não exposto pelo gateway; chamado pelo `payments`) — corpo `{ "budgetId": uuid, "paymentLinkId": string?, "paymentStatus": "PENDING"|"PAID"|"CANCELED"|"EXPIRED", "paidAt": instant? }`.
  - Exige `X-Internal-Token`; orçamento inexistente → 404; status inválido/`NONE` → 400.
  - Se o orçamento já tem `paymentLinkId` diferente do enviado, o evento é considerado obsoleto e ignorado com 200.
  - `PAID` é terminal: não rebaixa status e é idempotente (200); define `paidAt` se ausente, preservando o enviado ou usando o instante atual. Alterações de status não mudam o `status` do orçamento (kanban) nem a URL/link/valor.
  - Resposta mínima (`200` com mensagem de confirmação).

### Clientes

- `GET /clients?page=0&size=10&name=&status=`, `POST /clients`, `GET /clients/{id}`, `PUT /clients/{id}`, `DELETE /clients/{id}`.
- Campos: `name` e `phone` obrigatórios, `email` válido, `observations` opcional; status (`ClientStatus`): `NEW`, `WORKING`, `DONE`, `DELETED`.

### Dashboard e saúde

- `GET /dashboard` — `totalClients`, `pendingServices` (orçamentos `APPROVED`), `workingServices` (`WORKING`), `totalReceived` (soma dos itens de orçamentos `DONE`) e até 5 serviços recentes por criação.
- `GET /dashboard/kanban` — colunas `news` (`APPROVED`), `working` (`WORKING`) e `done` (`DONE`), ordenadas por `kanbanOrder`.
- `GET /ping`.

## DTO de resposta

`BudgetResponseDTO`: `id`, `title`, `description`, `terms`, `status`, `observations`, `validate`, `createdDate`, `clientName`, `client` (id), `approvalToken`, `approvalTokenExpiresAt`, `items`, `total`, `paymentUrl` (nullable), `paymentStatus`, `paymentLinkId` (nullable), `paidAt` (nullable).

### Pagamento

- `PaymentStatus`: `NONE` (padrão), `PENDING`, `PAID`, `CANCELED`, `EXPIRED` — persistido em `payment_status` (migration `V2__payment.sql`), exposto nos DTOs privado e público. `PUT /budgets/{id}` preserva os campos de pagamento; soft delete e isolamento por tenant continuam valendo.
- O `budgets` é o orquestrador: o frontend só chama o endpoint privado do orçamento e lê `paymentUrl`/`paymentStatus`/`paidAt` no DTO; o link público também reflete o estado de pagamento.

## Limitações conhecidas

- Geração de link exige `PAYMENTS_SERVICE_URL` e `INTERNAL_TOKEN` alinhados com o `payments`; sem as chaves Stripe no `payments` o endpoint responde 503.
- Não há cancelamento manual do link de pagamento pelo usuário; o status (`PAID`/`EXPIRED`/`CANCELED`) é atualizado pelo webhook do Stripe ou pelo job de expiração do `payments` via callback interno.
- O `returnUrl` padrão aponta para a página pública de aprovação do frontend (`BUDGETS_APPROVAL_PATH`, padrão `/app/budgets/approval/`); ajuste conforme o domínio/rotas do web.

- O link público (`approvalToken`) expira em `approvalTokenExpiresAt` e pode ser rotacionado pelo endpoint privado de regeneração; as rotas `/budgets/public/**` têm rate limit por IP (`BUDGETS_PUBLIC_RATE_LIMIT_PER_MINUTE`, padrão 60). Links já compartilhados deixam de funcionar depois de expirados ou regenerados.
- `ClientProducer`, `broker.queue.email.name=default.email` e `server.url=http://localhost:4001` são configuração legada não usada pelo fluxo atual.

## Banco e testes

Banco `budgets` com migrações Flyway (`V1__init.sql`, `V2__payment.sql`, `V3__backfill_approval_token.sql` — gera `approval_token` nos orçamentos antigos que ainda estavam com o token nulo; `V4__approval_token_expiration.sql` — adiciona `approval_token_expires_at` e preenche os links existentes pela validade/30 dias). Testes:

```bash
mvn -pl budgets -am test
```

O teste `BudgetTenantPostgresIntegrationTest` sobe PostgreSQL 17 real via Testcontainers
(requer Docker; é ignorado automaticamente sem Docker), aplica as migrações Flyway com
`ddl-auto=validate` e cobre CRUD, isolamento entre usuários, soft delete e transições/ordem
do kanban.
