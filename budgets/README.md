# Budgets

Serviço do produto EHS Orçamentos: clientes, orçamentos com itens, aprovação por link público, pipeline kanban, cobrança por **link de pagamento Stripe** (orquestrada pelo `budgets`) e integração de pagamentos recebidos com o **Finanças** (restrita ao plano pago).

## Configuração

- Porta: `8383`; banco `budgets` (PostgreSQL, Flyway, `ddl-auto=validate`); registrado no Eureka; RabbitMQ configurado.
- Swagger: `/budgets/swagger-ui/index.html` (via gateway) / docs `/v3/api-docs`.
- Segurança stateless: rotas privadas exigem `X-User-ID` (UUID válido; ausência/inválido → 400/401) injetado pelo gateway; isolamento por tenant com filtro Hibernate `userFilter` + queries `findByIdAndUserId` e `@SQLRestriction` para soft delete. Públicas: `/ping`, `/budgets/public/**`, actuator, Swagger/docs e `/error`. Rotas `/internal/**` não passam pelo gateway e exigem `X-Internal-Token` igual a `INTERNAL_TOKEN` (comparação em tempo constante; ausente/errado/blank → 403).
- Todas as rotas abaixo são internas; pelo gateway recebem o prefixo `/budgets` (ex.: `GET /budgets/budgets` externo).
- Integrações entre serviços: `PAYMENTS_SERVICE_URL` (padrão `http://localhost:8282`; compose `http://payments:8282`), `FINANCES_SERVICE_URL` (padrão `http://localhost:8989`; compose `http://finances:8989`) e `INTERNAL_TOKEN` (header `X-Internal-Token`). Cliente de entitlements em memória (mesmo padrão do Finanças): `BUDGETS_ENTITLEMENTS_REQUEST_TIMEOUT` (padrão `3s`), `BUDGETS_ENTITLEMENTS_CACHE_TTL` (padrão `60s`), `BUDGETS_ENTITLEMENTS_STALE_TTL` (padrão `24h`) e `BUDGETS_ENTITLEMENTS_MAX_ENTRIES` (padrão `10000`, evicção LRU); em falha do `payments` usa o último valor por até 24 h e depois trata como `FREE`; `ADMIN` passa sem consultar o `payments`.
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
  - O valor enviado é o total do orçamento (mesmo cálculo do `BudgetResponseDTO`), convertido de reais para centavos com `HALF_UP`; total nulo/zero/negativo → 400.
  - Se `paymentStatus=PENDING` e já existe `paymentUrl`, devolve o DTO atual sem chamar o `payments` (idempotente). Se houver link `PAID` no `payments` → 409.
  - Chama o `payments` em `POST {PAYMENTS_SERVICE_URL}/internal/payment-links` com `X-Internal-Token`, enviando orçamento, usuário, `approvalToken`, nome/e-mail do cliente, valor base em centavos, `BRL`, descrição (título) e `returnUrl` = URL pública da página de aprovação (`SERVER_URL` + `BUDGETS_APPROVAL_PATH` + token).
  - O `payments` calcula e embute a taxa estimada de cartão (gross-up) e devolve `amountCents` (total), `baseAmountCents` e `feeAmountCents`. O `budgets` valida `total = base + fee` e persiste `payment_url`, `payment_status=PENDING`, `payment_link_id`, `payment_amount_cents`, `payment_base_amount_cents` e `payment_fee_amount_cents`, devolvendo o DTO atualizado.
  - O prestador precisa ter conta Stripe Connect pronta: sem conta ou cadastro incompleto o `payments` responde **409** com mensagem orientando a concluir em Configurações > Pagamentos; o `budgets` propaga esse **409** e a mensagem.
  - Falha de configuração/indisponibilidade do `payments` → 503; erro do `payments`/resposta inválida → 502, sem vazar detalhes internos.
- `POST /budgets/{id}/finance-sync/retry` — privado, dono do orçamento (externo `/budgets/budgets/{id}/finance-sync/retry`). Reenvia ao Finanças a receita de um orçamento `PAID` que não está `SYNCED`:
  - Só aceita orçamento `PAID` (demais → 409 `Somente orçamentos pagos podem ser sincronizados com o Finanças`). Se já está `SYNCED`, devolve o DTO atual sem chamar o Finanças (idempotente).
  - Exige plano com `financesIntegration` (402 `PLAN_LIMIT_EXCEEDED` se não); exige configuração existente e ativa (409 `Ative a integração com o Finanças nas configurações`) e conta/categoria preenchidas (409 `Selecione a conta PJ e a categoria de entrada do Finanças`).
  - Executa a sincronização e devolve o `BudgetResponseDTO` com o resultado: em falha do Finanças responde **200** com `financeSyncStatus=FAILED` e `financeSyncError` preenchido (não lança exceção).

### Callback interno de pagamento

- `POST /internal/budgets/payment-status` (não exposto pelo gateway; chamado pelo `payments`) — corpo `{ "budgetId": uuid, "paymentLinkId": string?, "paymentStatus": "PENDING"|"PAID"|"CANCELED"|"EXPIRED", "paidAt": instant? }`.
  - Exige `X-Internal-Token`; orçamento inexistente → 404; status inválido/`NONE` → 400.
  - Se o orçamento já tem `paymentLinkId` diferente do enviado, o evento é considerado obsoleto e ignorado com 200.
  - `PAID` é terminal: não rebaixa status e é idempotente (200); define `paidAt` se ausente, preservando o enviado ou usando o instante atual. Alterações de status não mudam o `status` do orçamento (kanban) nem a URL/link/valor.
  - Ao marcar `PAID` (ou receber `PAID` repetido ainda não sincronizado), dispara `syncIfEligible` para gerar a receita no Finanças (ver seção de integração). Falhas na sincronização são absorvidas no próprio orçamento (`FAILED`/`SKIPPED`), sem quebrar o callback para o `payments`.
  - Resposta mínima (`200` com mensagem de confirmação).

### Integração com Finanças

- Gate de plano: a integração é exclusiva do plano pago (`BUDGETS`/`ALL` ou `ADMIN`) via feature `financesIntegration` do `payments`; sem plano, `PUT /finance-settings` com `syncEnabled=true`, listagem de contas/categorias e criação de conta PJ respondem **402** `PLAN_LIMIT_EXCEEDED` com `{code, feature:"financesIntegration", limit:0, current:null, message}`. `GET /finance-settings` sempre responde e traz `planActive=false` quando o plano não cobre a feature.
- `GET /finance-settings` — privado; devolve `DefaultResponse<{ syncEnabled, accountId, categoryId, planActive }>` (padrão `syncEnabled=false`, `accountId/categoryId=null` quando nunca configurado).
- `PUT /finance-settings` — privado; corpo `{ "syncEnabled": true|false, "accountId": string? (até 80), "categoryId": uuid? }` (`syncEnabled` obrigatório → 400). Com `syncEnabled=true`, exige plano (`402`), `accountId` e `categoryId` (400 `Selecione uma conta PJ do Finanças para ativar a sincronização` / `Selecione uma categoria de entrada do Finanças para ativar a sincronização`), valida que a conta é **PJ própria** do usuário no Finanças (400 `Selecione uma conta PJ própria do Finanças`) e que a categoria é de entrada (400 `Selecione uma categoria de entrada do Finanças`). Com `syncEnabled=false` salva desligado (pode limpar/ignorar conta/categoria).
- `GET /finance-settings/accounts` — privado, exige plano; lista contas **PJ próprias** do usuário no Finanças (`{id, name, currency}[]`, sem envelope adicional além do `DefaultResponse`).
- `POST /finance-settings/accounts` — privado, exige plano; corpo `{ "name": string (obrigatório, até 120) }`; cria conta PJ no Finanças e devolve **201** `{id, name, currency}`. Permite ao prestador criar a conta PJ sem sair do Orçamentos.
- `GET /finance-settings/categories` — privado, exige plano; lista categorias de **entrada** do Finanças (`{id, title, color?, defaultKey?}[]`).
- Integração via `FINANCES_SERVICE_URL` + `X-Internal-Token` + `X-User-ID`: erros do Finanças são mapeados para `503` (indisponível/timeout), `502` (falha de integração/resposta inválida) ou repassando 4xx; `402` do Finanças (limite do plano free do Finanças, ex.: criar 2ª conta PJ) vira **409** no `budgets` com a mensagem do Finanças.
- Sincronização automática (`syncIfEligible`, somente para orçamentos `PAID` e ainda não `SYNCED`):
  - Sem configuração, com `syncEnabled=false` ou plano sem `financesIntegration` → `financeSyncStatus=SKIPPED`.
  - Configuração ativa e plano válido, mas sem conta/categoria → `FAILED` com `Configuração da integração com o Finanças incompleta`.
  - Senão chama `POST /internal/finance/transactions/income` no Finanças com a conta PJ, a categoria de entrada, valor = `paymentBaseAmountCents` (fallback `paymentAmountCents`, em reais), título `Orçamento {título} - {cliente}`, data de competência = dia de `paidAt` (ou agora) em `America/Sao_Paulo`, `importKey = budgetId` e `importSource = BUDGETS`. Sucesso → `SYNCED` + `financeTransactionId` + `financeSyncedAt`; erro → `FAILED` + `financeSyncError` (até 500 chars).
  - A idempotência é garantida no Finanças pelo `importKey`: chamadas repetidas devolvem a mesma transação sem duplicar.

### Clientes

- `GET /clients?page=0&size=10&name=&status=`, `POST /clients`, `GET /clients/{id}`, `PUT /clients/{id}`, `DELETE /clients/{id}`.
- Campos: `name` e `phone` obrigatórios, `email` válido, `observations` opcional; status (`ClientStatus`): `NEW`, `WORKING`, `DONE`, `DELETED`.

### Dashboard e saúde

- `GET /dashboard` — `totalClients`, `pendingServices` (orçamentos `APPROVED`), `workingServices` (`WORKING`), `totalReceived` (soma dos itens de orçamentos `DONE`) e até 5 serviços recentes por criação.
- `GET /dashboard/kanban` — colunas `news` (`APPROVED`), `working` (`WORKING`) e `done` (`DONE`), ordenadas por `kanbanOrder`.
- `GET /ping`.

## DTO de resposta

`BudgetResponseDTO`: `id`, `title`, `description`, `terms`, `status`, `observations`, `validate`, `createdDate`, `clientName`, `client` (id), `approvalToken`, `approvalTokenExpiresAt`, `items`, `total`, `paymentUrl` (nullable), `paymentStatus`, `paymentLinkId` (nullable), `paymentAmountCents` (total com taxa, nullable), `paymentBaseAmountCents` (valor do orçamento, nullable), `paymentFeeAmountCents` (taxa embutida, padrão `0`), `paidAt` (nullable), `financeSyncStatus` (`NONE` padrão, `SYNCED`, `FAILED`, `SKIPPED`), `financeTransactionId` (nullable), `financeSyncedAt` (nullable), `financeSyncError` (nullable, até 500 chars).

### Pagamento

- `PaymentStatus`: `NONE` (padrão), `PENDING`, `PAID`, `CANCELED`, `EXPIRED` — persistido em `payment_status` (migration `V2__payment.sql`), exposto nos DTOs privado e público. `PUT /budgets/{id}` preserva os campos de pagamento; soft delete e isolamento por tenant continuam valendo.
- O `budgets` é o orquestrador: o frontend só chama o endpoint privado do orçamento e lê `paymentUrl`/`paymentStatus`/`paymentAmountCents`/`paymentBaseAmountCents`/`paymentFeeAmountCents`/`paidAt`/`financeSync*` no DTO; o link público também reflete o estado de pagamento e o detalhamento da taxa.
- `FinanceSyncStatus`: `NONE` (ainda não pago), `SYNCED` (receita criada no Finanças), `FAILED` (tentou e falhou; ver `financeSyncError`), `SKIPPED` (pago sem integração ativa/plano naquele momento). O status não altera o kanban nem o pagamento; pode ser reenviado por `POST /budgets/{id}/finance-sync/retry` enquanto não `SYNCED`.

## Limitações conhecidas

- Geração de link exige `PAYMENTS_SERVICE_URL`, `FINANCES_SERVICE_URL` (quando usar a integração) e `INTERNAL_TOKEN` alinhados com os serviços; sem as chaves Stripe no `payments` o endpoint responde 503. O link também exige que o prestador tenha concluído o onboarding Stripe Connect no `payments` (senão 409).
- A sincronização com o Finanças depende de plano pago (`financesIntegration`), configuração ativa com conta PJ e categoria de entrada válidas e do Finanças disponível. Se um pagamento chegar sem integração ativa/plano, fica `SKIPPED`; depois de ativar, é preciso reenviar manualmente por orçamento (`retry`). Falhas pontuais do Finanças ficam `FAILED` e também dependem de `retry` (não há job de reprocessamento automático).
- Não há cancelamento manual do link de pagamento pelo usuário; o status (`PAID`/`EXPIRED`/`CANCELED`) é atualizado pelo webhook do Stripe ou pelo job de expiração do `payments` via callback interno.
- O `returnUrl` padrão aponta para a página pública de aprovação do frontend (`BUDGETS_APPROVAL_PATH`, padrão `/app/budgets/approval/`); ajuste conforme o domínio/rotas do web.

- O link público (`approvalToken`) expira em `approvalTokenExpiresAt` e pode ser rotacionado pelo endpoint privado de regeneração; as rotas `/budgets/public/**` têm rate limit por IP (`BUDGETS_PUBLIC_RATE_LIMIT_PER_MINUTE`, padrão 60). Links já compartilhados deixam de funcionar depois de expirados ou regenerados.
- `ClientProducer`, `broker.queue.email.name=default.email` e `server.url=http://localhost:4001` são configuração legada não usada pelo fluxo atual.

## Banco e testes

Banco `budgets` com migrações Flyway (`V1__init.sql`, `V2__payment.sql`, `V3__backfill_approval_token.sql` — gera `approval_token` nos orçamentos antigos que ainda estavam com o token nulo; `V4__approval_token_expiration.sql` — adiciona `approval_token_expires_at` e preenche os links existentes pela validade/30 dias; `V5__finance_integration.sql` — adiciona `payment_base_amount_cents`/`payment_fee_amount_cents` com backfill, `finance_sync_status`/`finance_transaction_id`/`finance_sync_error`/`finance_synced_at` e a tabela `finance_settings` por usuário). Testes:

```bash
mvn -pl budgets -am test
```

O teste `BudgetTenantPostgresIntegrationTest` sobe PostgreSQL 17 real via Testcontainers
(requer Docker; é ignorado automaticamente sem Docker), aplica as migrações Flyway com
`ddl-auto=validate` e cobre CRUD, isolamento entre usuários, soft delete e transições/ordem
do kanban.
