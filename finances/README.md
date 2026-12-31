# Finances API: contas, compartilhamento, transações, metas, cartões e projeções

Serviço do produto EHS Finanças. Todas as rotas abaixo ficam sob `/finances` no gateway e usam o usuário autenticado (`X-User-ID` injetado pelo gateway; o cliente não envia `userId`). Queries são isoladas pelo filtro Hibernate por usuário; operações vinculadas a contas verificam se o usuário é o dono ou membro **ACTIVE** da conta.

## Configuração

- Porta: `8989`; banco `finances` (PostgreSQL, Flyway, `ddl-auto=validate`); registrado no Eureka.
- Swagger: `/finances/swagger-ui/index.html` (via gateway).
- Variáveis/propriedades:
  - `SPRING_DATASOURCE_*`, `SPRING_RABBITMQ_HOST/PORT/USERNAME/PASSWORD` (timeout de conexão 3s).
  - `FINANCES_NOTIFICATIONS_ENABLED` (padrão `true`) e `NOTIFICATIONS_QUEUE` (padrão `default.notifications`).
  - `FINANCES_INVITE_TTL_HOURS` (padrão `168`), `FINANCES_INVITE_PATH` (padrão `/app/finances/?invite=`) e `SERVER_URL` (base do link; `finances.invite.url-base`).
  - `USERS_SERVICE_URL` e `INTERNAL_TOKEN` para consultar perfis internos do `users` (`/internal/profiles`) nos convites e para os endpoints internos consumidos pelo `assistant` e pelo `budgets`/`shops` (integrações de Orçamentos e Compras em `/internal/finance/**`).
  - `PAYMENTS_SERVICE_URL` (padrão `http://localhost:8282`; compose `http://payments:8282`) e `INTERNAL_TOKEN` (header `X-Internal-Token`) para o cliente de entitlements (`GET /internal/entitlements?userId=`). Sem `INTERNAL_TOKEN`/URL configurada, ou com o `payments` indisponível sem cache, o `finances` opera em FREE sem falhar o boot nem as rotas.
  - Cliente de entitlements (em memória por instância, sem Redis): `FINANCES_ENTITLEMENTS_REQUEST_TIMEOUT` (padrão `3s`), `FINANCES_ENTITLEMENTS_CACHE_TTL` (padrão `60s`), `FINANCES_ENTITLEMENTS_STALE_TTL` (padrão `24h`) e `FINANCES_ENTITLEMENTS_MAX_ENTRIES` (padrão `10000`, evicção LRU).
- Enums: `FinancialAccountType` (`PF`, `PJ`); `TransactionEntryType` (`NORMAL`, `CARD`, `TRANSFER`, `INVOICE_PAYMENT`); `TransactionStatus` (`OK`, `PENDING`, `REVIEW`, `DELAY`, `DELETED`); `RecurrenceStatus` (`ACTIVE`, `PENDING`, `INACTIVE`, `PAYED`, `DELETED`); `RecurrenceType` (`INSTALLMENT`, `MONTH`); `GoalMode` (`FIXED`, `PERCENT_INCOME`); `CategoryClassification` (`ESSENTIAL`, `RECREATION`, `INVESTMENT`); `CategoryStatus` (`ACTIVE`, `DELETED`); `AccountMemberStatus` (`PENDING`, `ACTIVE`, `DECLINED`, `REVOKED`, `EXPIRED`); `CardStatus` (`ACTIVE`, `DELETED`); `InvoiceStatus` (`OPEN`, `PARTIAL`, `PAID`).

## Assinaturas e limites do plano (Finanças)

O plano do Finanças (`FREE`/`PAY`) vem do `payments` via `GET /internal/entitlements?userId=` com header `X-Internal-Token` (contrato `FINANCES`: features `memberInvites`, `transfers`, `statementImport`, `unlimitedAccounts`, `unlimitedCards`; limites `accountsPf=1`, `accountsPj=1`, `cardsPerAccount=1` no FREE; no PAY features `true` e limites `null` = ilimitado). A resposta é consumida por um cliente reutilizável do módulo `common` (`CachingEntitlementsClient`/`Entitlements`/`EntitlementsClientConfig`):

- **Cache/resiliência:** cache curto por usuário (`FINANCES_ENTITLEMENTS_CACHE_TTL`, padrão 60 s) com limite de entradas (LRU); em falha/timeout/HTTP inválido do `payments`, usa o último valor conhecido em cache por até `FINANCES_ENTITLEMENTS_STALE_TTL` (padrão 24 h); passado isso — ou se o usuário nunca foi consultado — trata como **FREE**. Timeout curto padrão de 3 s. Tokens e payloads não são logados.
- **ADMIN:** o gateway injeta `X-User-ID` e `X-User-Roles` (CSV); o `finances` lê as roles no `UserContext` e a role `ADMIN` passa por todos os gates **sem consultar o `payments`**.
- **Bloqueio:** todas as ações abaixo retornam **HTTP 402** com corpo próprio (fora do envelope `DefaultResponse`), sempre com `message` amigável em pt-BR:
  ```json
  {"code":"PLAN_LIMIT_EXCEEDED","feature":"accountsPf","limit":1,"current":1,"message":"Seu plano atual permite no máximo 1 conta PF. Faça upgrade para criar mais contas."}
  ```
  Para features booleanas (`memberInvites`, `transfers`, `statementImport`) o corpo usa consistentemente `limit: 0` e `current: null` (sem contador). Nos limites numéricos (`accountsPf`, `accountsPj`, `cardsPerAccount`), `limit` é o teto do plano e `current` a contagem atual que motivou o bloqueio.

| Ação bloqueada | Feature/limite no 402 | Contagem e usuário cujo plano decide |
| --- | --- | --- |
| `POST /finances/accounts` | `accountsPf` ou `accountsPj` (respeita `unlimitedAccounts`) | Contas persistidas do **usuário autenticado/dono** por tipo (`PF`/`PJ`). O domínio de conta não tem status/soft delete, então todas as contas do dono daquele tipo contam (inclusive a conta PF padrão `PF-<userId>` quando já existe); contas de membros não contam para o membro. |
| `POST /finances/cards` | `cardsPerAccount` (respeita `unlimitedCards`) | Cartões `ACTIVE` da conta (`DELETED` não contam). O plano é sempre do **dono da conta**, mesmo quando um membro `ACTIVE` cria o cartão. |
| `POST /finances/accounts/{id}/members` e `.../resend` | `memberInvites` | Plano do **dono da conta**; `invite` e `resend` são bloqueados no FREE. O aceite/recusa de convites recebidos (`/account-invites/**`) continua disponível ao convidado independentemente do plano. |
| `POST /finances/transfers` | `transfers` | Plano do **dono da conta de origem** (`fromAccountId`), não do destino nem do membro chamador. |
| `POST /finances/transactions/import/preview` e `/import/confirm` | `statementImport` | Plano do **dono da conta** informada (`accountService.ownerOf(accountId)`). |

Leitura, edição, exclusão, listagem e demais fluxos do que já existe **não** são bloqueados pelo plano. A validação de acesso à conta (404/403) continua acontecendo antes do gate.

## Contas e compartilhamento

- `GET /finances/accounts` — retorna as contas em que o usuário é `OWNER` e as contas de membros com status `ACTIVE` (campo `role`: `OWNER`/`MEMBER`), incluindo `id`, `name`, `type`, `openingBalance`, saldo atual (`balance`) e `currency` (`BRL`). Cria automaticamente a conta PF padrão (`id="PF-<userId>"`, nome `Conta pessoal`, saldo inicial 0) e, na primeira execução, migra transações/recorrências legadas sem `accountId` (transações legadas vinculadas a recorrência herdam a direção de entrada/saída).
- `POST /finances/accounts` — cria conta (`name` até 120, `type` `PF`/`PJ`, `openingBalance` ≥ 0). O dono recebe `role=OWNER`. No FREE o dono pode ter no máximo 1 conta PF e 1 conta PJ (acima disso → **402** `PLAN_LIMIT_EXCEEDED`; ver seção de assinaturas); criação por usuário `ADMIN` passa sem consultar o `payments`.
- `GET /finances/accounts/{accountId}` — detalhe; `PUT /finances/accounts/{accountId}` — edita nome/saldo inicial, **somente dono**. Acesso a conta alheia sem vínculo ativo resulta em **404**.
- Transações, recorrências, cartões, metas, transferências e dashboard aceitam/validam `accountId` (string até 80); omitir `accountId` em fluxos legados de transação/recorrência usa a conta PF padrão. Categorias visíveis incluem as de todos os usuários ligados às contas compartilhadas (`visibleUserIds`), mas editar/excluir categoria continua restrito ao dono dela.

### Membros e convites

- `GET /finances/accounts/{accountId}/members` — **somente dono** (lista o dono e os membros `PENDING`/`ACTIVE` da conta). Membro `ACTIVE` recebe **403** (`Only the account owner can manage members`); usuário sem acesso à conta continua recebendo **404**.
- `POST /finances/accounts/{accountId}/members` — **somente dono** e sujeito ao plano do dono (`memberInvites`; FREE → **402**). Corpo `{ "email": "..." }`. O e-mail é normalizado; não pode ser o do dono nem duplicar vínculo ativo; se a conta já houve vínculo pendente/expirado, é reutilizado. O perfil existente no `users` é consultado para preencher nome/`userId`; e-mails sem conta podem ser convidados e vinculados no aceite.
- `POST /finances/accounts/{accountId}/members/{memberId}/resend` — reenvia convite `PENDING`/`EXPIRED` (somente dono; sujeito ao mesmo gate `memberInvites` do plano do dono).
- `DELETE /finances/accounts/{accountId}/members/{memberId}` — revoga convite `PENDING` ou acesso `ACTIVE`; membro ativo removido recebe e-mail de remoção (somente dono).
- `GET /finances/account-invites` — convites pendentes do usuário (combina por `userId` e por e-mail normalizado; expira vencidos em UTC).
- `POST /finances/account-invites/accept` e `/decline` — corpo `{ "token": "..." }` (até 64 caracteres).
- `POST /finances/account-invites/{inviteId}/accept` e `/decline` — aceite/recusa por id (usado pelo app quando o convite chega sem token no link). O aceite valida que o convite pertence ao usuário/e-mail autenticado. Esses fluxos do convidado **não** passam pelo gate de plano do dono (o convidado continua aceitando/recusando no FREE).

Convite: token aleatório de 48 hex, validade em horas (`FINANCES_INVITE_TTL_HOURS`, padrão 168), persistido no banco com status; e-mails via RabbitMQ (`FINANCES_ACCOUNT_INVITE` com botão `SERVER_URL` + `FINANCES_INVITE_PATH` + token; `FINANCES_ACCOUNT_REMOVED` sem botão). Falhas do broker/serialização são absorvidas para não quebrar a operação. Respostas: `AccountMembersResponse` (conta, dono, lista de membros), `AccountMemberResponse` (`id`, `accountId`, `email`, `name`, `userId`, `status`, `expiresAt`, `acceptedAt`, `createdAt`, `token` — token só é devolvido ao dono para convite pendente), `IncomingAccountInviteResponse`.

## Categorias

- `GET /finances/categories`, `GET /finances/categories/{id}`, `POST /finances/categories`, `PUT /finances/categories/{id}`, `DELETE /finances/categories/{id}`.
- Categorias padrão (`ESSENTIAL`, `RECREATION`, `INVESTMENT`) são semeadas por usuário ao listar/garantir categoria de investimento; ordenação: receitas primeiro, maior meta primeiro, título crescente. Categoria de receita força `goal=0`; classificação padrão `ESSENTIAL`.
- Visíveis as categorias dos usuários com contas compartilhadas ativas; `PUT`/`DELETE` apenas pelo dono; exclusão lógica (`DELETED`).

## Transações e importação

- `GET /finances/transactions` (paginado; filtros de conta/período conforme controller), `GET /finances/transactions/{id}`, `POST /finances/transactions`, `PUT /finances/transactions/{id}`, `DELETE /finances/transactions/{id}`.
- Criação (`AddTransactionRequestDTO`): `title` obrigatório, `value` ≥ 0,01, `income`, `executionDate`, `categoryID` opcional (direção precisa bater com a categoria), `recurrencyID` opcional (mesma conta), `accountId` opcional, `status` opcional, `creditCardId` opcional (somente despesa na mesma conta). Rejeita `DELETED`. Transações `TRANSFER` e `INVOICE_PAYMENT` não são editáveis/excluíveis por este CRUD; compras de cartão seguem regras de fatura/ciclo.
- `PUT /finances/transactions/{id}` aceita `value`/`title` obrigatórios e campos opcionais, incluindo `clearCreditCard=true` para desvincular cartão (volta a `NORMAL`); alteração de categoria sincroniza a recorrência. `POST /finances/transactions/{id}/confirm` confirma apenas transação `PENDING`, com valor opcional `{ "value": ... }` > 0.
- Importação de extratos:
  - `POST /finances/transactions/import/preview`
  - `POST /finances/transactions/import/confirm`
  - `PUT /finances/transactions/{id}/review`
  - `GET /finances/transactions/{id}/import-audit`

Prévia e confirmação recebem `accountId`, `source` e até 1.000 linhas já interpretadas pelo cliente. Cada linha contém `description`, `amount` positivo, `income`, `date` (`YYYY-MM-DD`), `categoryId` opcional e `sourceTransactionId` opcional. O servidor valida os campos, cria uma chave SHA-256 por conta e referência (ou, sem referência, por data/valor/direção/descrição normalizada), e retorna duplicatas na prévia. A confirmação ignora chaves repetidas e salva as novas transações com status `REVIEW`, preservando descrição original e categoria opcional. A revisão recebe `{ "approved": true, "categoryId": "..." }` para validar e efetivar; com `approved: false`, descarta o lançamento.

Prévia e confirmação são bloqueadas no FREE (**402** `statementImport`, plano do dono da conta); revisão e auditoria de importações existentes não são bloqueadas. O arquivo original não é armazenado e o serviço não registra conteúdo das linhas em logs. A chave de fallback pode colidir em duas operações legítimas com mesma data, valor, direção e descrição; bancos que fornecem identificador estável devem enviá-lo em `sourceTransactionId`. O endpoint recebe linhas já interpretadas pelo web; não recebe multipart nem converte CSV/OFX no servidor. O log de auditoria registra eventos (`IMPORT_PREVIEW`, `IMPORT_CONFIRM`, `REVIEW_APPROVED`/etc.) sem gravar valores ou descrições; o histórico continua consultável para transações descartadas (o endpoint ignora o `@SQLRestriction` somente nessa leitura e mantém a validação de acesso à conta).

## Recorrências

- `GET /finances/recurrences?page=0&size=10&accountId=`, `GET /finances/recurrences/{id}`, `POST /finances/recurrences`, `PUT /finances/recurrences/{id}`, `DELETE /finances/recurrences/{id}`, `POST /finances/recurrences/{id}/confirm`.
- `AddRecurrenceRequestDTO`: `day` (1..31), `income`, `categoryID` obrigatório (direção compatível), `type` (`INSTALLMENT`/`MONTH`), `installments`/`payed` ≥ 0 (para `INSTALLMENT`, `installments > 0` e `payed <= installments`), `value` ≥ 0,01, `title` obrigatório, `accountId` opcional, `status` opcional (padrão `ACTIVE`), `creditCardId` opcional (despesa de cartão apenas na mesma conta; sem cartão é permitido e não falha).
- `PUT` exige `day`/`title`/`value` e aceita demais campos, incluindo `clearCreditCard`; categoria/cartão só podem mudar enquanto `PENDING`; rejeita `DELETED`. `DELETE` remove ocorrências pendentes associadas e marca `DELETED`.
- Criação/materialização: gera as ocorrências previstas (mensais ou parcelas) como transações; confirmação (`/confirm`, somente `PENDING`, valor opcional > 0) marca a ocorrência do mês corrente como `OK` sem alterar o template; para `INSTALLMENT` incrementa `payed` e vira `PAYED` ao atingir o total.

## Transferências

- `POST /finances/transfers`, `GET /finances/transfers/{transferId}`, `PUT /finances/transfers/{transferId}`, `DELETE /finances/transfers/{transferId}`.
- Corpo: `fromAccountId`/`toAccountId` (opcionais em legado, até 80), `value` ≥ 0,01, `date` (`LocalDate`), `title` até 255. Contas precisam ser diferentes, ambas acessíveis e em BRL.
- Cria um par de transações `TRANSFER` com o mesmo `transferId` aleatório: saída (`income=false`) na origem e entrada (`income=true`) no destino, ambas `OK`. `POST` no FREE → **402** `transfers` (feature `transfers`), decidido pelo plano do dono da conta de origem; `PUT`/`DELETE`/`GET` de transferências existentes não são bloqueados. `PUT`/`DELETE` atualizam/apagam ambos os lados; `GET` valida exatamente duas pernas `OK` e acesso às contas. Resposta `TransferResponse`: `transferId`, `fromAccountId`, `toAccountId`, `value`, `date`, `title`, `status`, ids das transações de saída/entrada.

## Cartões e faturas

- `GET /finances/cards?accountId=`, `GET /finances/cards/{cardId}`, `POST /finances/cards`, `PUT /finances/cards/{cardId}`, `DELETE /finances/cards/{cardId}`.
- `POST /finances/cards`: `accountId`, `name` obrigatório, `cardLimit` ≥ 0 opcional, `closingDay` e `dueDay` (1..31), `initialBalance` ≥ 0 opcional — gera despesa `CARD` confirmada de "Saldo inicial do cartão" para a data atual. No FREE a conta pode ter no máximo 1 cartão `ACTIVE` (acima disso → **402** `cardsPerAccount`, plano do dono da conta; cartões `DELETED` não contam). Leitura/edição/exclusão de cartões existentes não são bloqueadas.
- `GET /finances/cards/{cardId}/invoices`; `POST /finances/cards/{cardId}/invoices/{invoiceMonth}/payments`; `DELETE /finances/cards/{cardId}/invoices/{invoiceMonth}/payments/{paymentId}`.
- Compras no cartão são despesas (`CARD`) e compõem a fatura pelo ciclo (`closingDay`/`dueDay`); faturas têm status `OPEN`, `PARTIAL` ou `PAID`. Pagamento exige `value` > 0, data não futura, valor ≤ saldo restante (e > 0), não pode haver compras de cartão pendentes no ciclo, e cria transação `INVOICE_PAYMENT`. Alterar ciclo é bloqueado se houver pagamentos ativos na fatura; excluir cartão é bloqueado se houver recorrência ativa vinculada ou saldo de fatura em aberto. Somente o dono da conta gerencia cartões.

## Metas mensais

- `GET /finances/goals?accountId={id}&periodMonth=YYYY-MM&page=0&size=50` (size máximo 200)
- `POST /finances/goals`
- `PUT /finances/goals/{id}`
- `DELETE /finances/goals/{id}`
- `GET /finances/goals/{id}/summary?periodMonth=YYYY-MM`
- `POST /finances/goals/{id}/contributions`
- `DELETE /finances/goal-contributions/{contributionId}`

O corpo da meta contém `accountId`, `title` (até 120), `mode` (`FIXED` ou `PERCENT_INCOME`), `amount` (≥ 0,01; percentuais aceitam de 0,01 a 100), `periodMonth` (`YYYY-MM`), `active`, e opcionalmente `initialBalance`, `objective`, `paused` e `reserve` (metas de reserva alimentam o indicador de custo de vida do dashboard). A base percentual soma apenas entradas de transações com status `OK` e mesma conta no mês, com competência por `executionDate` em UTC. Aporte (`amount` ≥ 0,01, `date`, `transactionId` opcional da mesma conta, `adjustment` opcional) é uma realização própria; cada transação só pode ser vinculada uma vez. Alterar uma meta para um mês atualiza a apuração daquele mês inteiro (não há versionamento por dia).

## Dashboard e projeção

- `GET /finances/dashboard/pending?accountId={id}&month=YYYY-MM&days=30` — itens pendentes/previstos (`days` padrão 30, 1..365; `month` estende o horizonte até o fim do mês).
- `GET /finances/dashboard/investments?accountId={id}` — resumo de aportes/retiradas/rendimentos de investimentos da conta.
- `GET /finances/dashboard/summary?accountId={id}&month=YYYY-MM&days=90` — saldo, entradas/saídas do mês, investimentos, patrimônio líquido, custo de vida/reserva, participação por categoria e faturas abertas (`days` padrão 90, 30..180).
- `GET /finances/dashboard/reports?accountId={id}&months=6` — relatório mensal por categoria (`months` padrão 6, 3..12).
- `GET /finances/dashboard/projection?accountId={id}&days=30|90|180` — projeção de fluxo de caixa. Retorna série diária, saldo projetado, itens confirmados/recorrentes, estimativas variáveis e nível de confiança. O saldo base usa saldo de abertura e transações `OK` até hoje. Recorrências mensais e parcelas ativas são previstas pelo dia cadastrado; transações futuras vinculadas à recorrência substituem a ocorrência daquele mês. Entradas e saídas variáveis usam médias dos seis meses completos anteriores, considerando apenas lançamentos `NORMAL` e excluindo compras `CARD`, transferências, pagamentos de fatura e lançamentos vinculados a recorrências; as médias são distribuídas pelos dias do mês. A confiança é `LOW` (<6 transações históricas variáveis), `MEDIUM` (6–23) ou `HIGH` (24+). A série é uma estimativa, não altera o saldo realizado. O horizonte aceita apenas 30, 90 ou 180 dias.

`month` combinado com `days` usa `DashboardHorizon` para estender o horizonte até o fim do mês.

## Preferências

- `GET /finances/preferences` e `PUT /finances/preferences` — corpo `{ "showBusinessAccount": true|false, "currency": "BRL" }` (`showBusinessAccount` obrigatório; moeda suportada `BRL`). Preferência não cria conta nem concede acesso.

## Endpoints internos (`/internal/assistant`)

Usados pelo serviço `assistant` (somente leitura), autenticados por `X-Internal-Token` comparado em tempo constante com `finances.internal-token` (`INTERNAL_TOKEN`), com o usuário em `X-User-ID` e validação de acesso à conta. Bloqueados no gateway (404) e ocultos do OpenAPI:

- `GET /internal/assistant/snapshot?accountId={id}&month=YYYY-MM` — visão consolidada da conta/período.
- `GET /internal/assistant/transactions?accountId={id}&from=YYYY-MM-DD&to=YYYY-MM-DD&category=&limit=40` — lançamentos (`limit` 1..50, padrão 40).
- `GET /internal/assistant/reports?accountId={id}&months=6` — relatório mensal (`months` 3..12, padrão 6).

## Endpoints internos (`/internal/finance`)

Usados pelo `budgets` (Orçamentos → Finanças) e pelo `shops` (Compras → Finanças): escolher/criar conta PJ, listar categorias de entrada/saída, lançar receita de orçamentos pagos e criar/atualizar/excluir a despesa de cada lista de compras. Mesma proteção das rotas internas: `X-Internal-Token` comparado em tempo constante com `INTERNAL_TOKEN` (ausente/errado/blank → **403**), usuário em `X-User-ID`, bloqueados no gateway (404) e ocultos do OpenAPI. Respostas em `DefaultResponse` (`data` com o conteúdo); erros de negócio seguem o padrão do Finanças (`400`/`404`/`402`).

- `GET /internal/finance/accounts` — lista as contas das quais o usuário é dono (`id`, `name`, `type`, `currency`), sem incluir contas compartilhadas de membros; garante a conta PF padrão do usuário (criada de forma lazy quando necessário, para o `shops` sempre ter uma conta selecionável).
- `POST /internal/finance/accounts` — cria conta **PJ** própria do usuário com saldo inicial `0`; corpo `{ "name": string }` (obrigatório, até 120). Resposta **201** `{id, name, type:"PJ", currency:"BRL"}`. Passa pelo gate de plano do Finanças: no FREE, se o usuário já tem a conta PJ permitida, responde **402** `PLAN_LIMIT_EXCEEDED` (`accountsPj`).
- `GET /internal/finance/income-categories` — lista as categorias de **entrada** visíveis ao usuário (`CategoryResponseDTO`), sem possibilitar edição/exclusão por esta rota.
- `GET /internal/finance/expense-categories` — lista as categorias de **saída** visíveis ao usuário (`CategoryResponseDTO`), semeando as padrão quando necessário e sem possibilitar edição/exclusão por esta rota.
- `POST /internal/finance/transactions/income` — lança uma transação de entrada:
  - Corpo: `{ "accountId": string, "categoryId": uuid, "value": >0.00, "title": string, "executionDate": "YYYY-MM-DD", "importKey": string, "importSource": string? }`.
  - Valida que a conta é **própria e do tipo PJ** (`400` `A conta de destino deve ser uma conta PJ própria`), que a categoria existe, é do usuário e é de entrada (`404` categoria inexistente; `400` `A categoria selecionada deve ser uma categoria de entrada`).
  - **Idempotente por `importKey`** (considerando inclusive transações excluídas): se já existe transação do usuário/conta com a chave, devolve `{transactionId, created:false}` sem duplicar; senão cria transação `income=true`, status `OK`, entry type `NORMAL`, com `importSource` (padrão `BUDGETS`) e `executionDate` fixada ao meio-dia UTC da data informada, devolvendo `{transactionId, created:true}`.
  - Sem efeito em saldo de contas compartilhadas além do normal do domínio; a transação criada aparece normalmente no extrato/dashboard do Finanças.
- `POST /internal/finance/transactions/expense` — cria ou atualiza a despesa de uma lista do Compras:
  - Corpo: `{ "accountId": string, "categoryId": uuid, "value": >0.00, "title": string, "executionDate": "YYYY-MM-DD", "importKey": string, "importSource": string? }`.
  - Valida que a conta é **própria** (`400` `A conta de destino deve ser uma conta própria`), que a categoria existe, é do usuário e é de saída (`404` categoria inexistente; `400` `A categoria selecionada deve ser uma categoria de saída`).
  - **Idempotente por `importKey`** (inclusive transações excluídas): se existe transação do usuário/conta com a chave, atualiza seus campos e status para `OK` e devolve `{transactionId, created:false}`; senão cria transação `income=false`, status `OK`, entry type `NORMAL`, com `importSource` (padrão `SHOPS`) e `executionDate` fixada ao meio-dia UTC da data informada, devolvendo `{transactionId, created:true}`.
- `DELETE /internal/finance/transactions/expense?accountId={id}&importKey={key}` — exclui logicamente (`status=DELETED`) a despesa correspondente de forma idempotente, devolvendo `{deleted:boolean}` (`false` se não existia ou já estava excluída).

## Saúde e testes

- `GET /finances/ping` → `pong`.
- Banco `finances` com migrações Flyway; a purga LGPD apaga membros, contas, transações, recorrências, cartões, metas, categorias, auditoria de importação e preferências (com trava para conta compartilhada com membro ativo).
- Testes: `mvn -pl finances -am test` (não dependem de um `payments` real; o cliente de entitlements é testado no `common` com `HttpServer` local e os gates com cliente mockado; as rotas `/internal/finance/**` têm testes de serviço/controller com idempotência, validação de conta/categoria e despesas).
