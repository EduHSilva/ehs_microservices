# Finances API: contas, compartilhamento, transações, metas, cartões e projeções

Serviço do produto EHS Finanças. Todas as rotas abaixo ficam sob `/finances` no gateway e usam o usuário autenticado (`X-User-ID` injetado pelo gateway; o cliente não envia `userId`). Queries são isoladas pelo filtro Hibernate por usuário; operações vinculadas a contas verificam se o usuário é o dono ou membro **ACTIVE** da conta.

## Configuração

- Porta: `8989`; banco `finances` (PostgreSQL, Flyway, `ddl-auto=validate`); registrado no Eureka.
- Swagger: `/finances/swagger-ui/index.html` (via gateway).
- Variáveis/propriedades:
  - `SPRING_DATASOURCE_*`, `SPRING_RABBITMQ_HOST/PORT/USERNAME/PASSWORD` (timeout de conexão 3s).
  - `FINANCES_NOTIFICATIONS_ENABLED` (padrão `true`) e `NOTIFICATIONS_QUEUE` (padrão `default.notifications`).
  - `FINANCES_INVITE_TTL_HOURS` (padrão `168`), `FINANCES_INVITE_PATH` (padrão `/app/finances/?invite=`) e `SERVER_URL` (base do link; `finances.invite.url-base`).
  - `USERS_SERVICE_URL` e `INTERNAL_TOKEN` para consultar perfis internos do `users` (`/internal/profiles`) nos convites.
  - `finances.internal-token` (`INTERNAL_TOKEN`) para os endpoints internos consumidos pelo `assistant`.
- Enums: `FinancialAccountType` (`PF`, `PJ`); `TransactionEntryType` (`NORMAL`, `CARD`, `TRANSFER`, `INVOICE_PAYMENT`); `TransactionStatus` (`OK`, `PENDING`, `REVIEW`, `DELAY`, `DELETED`); `RecurrenceStatus` (`ACTIVE`, `PENDING`, `INACTIVE`, `PAYED`, `DELETED`); `RecurrenceType` (`INSTALLMENT`, `MONTH`); `GoalMode` (`FIXED`, `PERCENT_INCOME`); `CategoryClassification` (`ESSENTIAL`, `RECREATION`, `INVESTMENT`); `CategoryStatus` (`ACTIVE`, `DELETED`); `AccountMemberStatus` (`PENDING`, `ACTIVE`, `DECLINED`, `REVOKED`, `EXPIRED`); `CardStatus` (`ACTIVE`, `DELETED`); `InvoiceStatus` (`OPEN`, `PARTIAL`, `PAID`).

## Contas e compartilhamento

- `GET /finances/accounts` — retorna as contas em que o usuário é `OWNER` e as contas de membros com status `ACTIVE` (campo `role`: `OWNER`/`MEMBER`), incluindo `id`, `name`, `type`, `openingBalance`, saldo atual (`balance`) e `currency` (`BRL`). Cria automaticamente a conta PF padrão (`id="PF-<userId>"`, nome `Conta pessoal`, saldo inicial 0) e, na primeira execução, migra transações/recorrências legadas sem `accountId` (transações legadas vinculadas a recorrência herdam a direção de entrada/saída).
- `POST /finances/accounts` — cria conta (`name` até 120, `type` `PF`/`PJ`, `openingBalance` ≥ 0). O dono recebe `role=OWNER`.
- `GET /finances/accounts/{accountId}` — detalhe; `PUT /finances/accounts/{accountId}` — edita nome/saldo inicial, **somente dono**. Acesso a conta alheia sem vínculo ativo resulta em **404**.
- Transações, recorrências, cartões, metas, transferências e dashboard aceitam/validam `accountId` (string até 80); omitir `accountId` em fluxos legados de transação/recorrência usa a conta PF padrão. Categorias visíveis incluem as de todos os usuários ligados às contas compartilhadas (`visibleUserIds`), mas editar/excluir categoria continua restrito ao dono dela.

### Membros e convites

- `GET /finances/accounts/{accountId}/members` — lista dono e membros (qualquer usuário com acesso à conta).
- `POST /finances/accounts/{accountId}/members` — **somente dono**. Corpo `{ "email": "..." }`. O e-mail é normalizado; não pode ser o do dono nem duplicar vínculo ativo; se a conta já houve vínculo pendente/expirado, é reutilizado. O perfil existente no `users` é consultado para preencher nome/`userId`; e-mails sem conta podem ser convidados e vinculados no aceite.
- `POST /finances/accounts/{accountId}/members/{memberId}/resend` — reenvia convite `PENDING`/`EXPIRED` (somente dono).
- `DELETE /finances/accounts/{accountId}/members/{memberId}` — revoga convite `PENDING` ou acesso `ACTIVE`; membro ativo removido recebe e-mail de remoção (somente dono).
- `GET /finances/account-invites` — convites pendentes do usuário (combina por `userId` e por e-mail normalizado; expira vencidos em UTC).
- `POST /finances/account-invites/accept` e `/decline` — corpo `{ "token": "..." }` (até 64 caracteres).
- `POST /finances/account-invites/{inviteId}/accept` e `/decline` — aceite/recusa por id (usado pelo app quando o convite chega sem token no link). O aceite valida que o convite pertence ao usuário/e-mail autenticado.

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

O arquivo original não é armazenado e o serviço não registra conteúdo das linhas em logs. A chave de fallback pode colidir em duas operações legítimas com mesma data, valor, direção e descrição; bancos que fornecem identificador estável devem enviá-lo em `sourceTransactionId`. O endpoint recebe linhas já interpretadas pelo web; não recebe multipart nem converte CSV/OFX no servidor. O log de auditoria registra eventos (`IMPORT_PREVIEW`, `IMPORT_CONFIRM`, `REVIEW_APPROVED`/etc.) sem gravar valores ou descrições; limitação conhecida: transação importada descartada não é encontrada pelo `GET .../import-audit` por causa do soft delete + `@SQLRestriction`.

## Recorrências

- `GET /finances/recurrences?page=0&size=10&accountId=`, `GET /finances/recurrences/{id}`, `POST /finances/recurrences`, `PUT /finances/recurrences/{id}`, `DELETE /finances/recurrences/{id}`, `POST /finances/recurrences/{id}/confirm`.
- `AddRecurrenceRequestDTO`: `day` (1..31), `income`, `categoryID` obrigatório (direção compatível), `type` (`INSTALLMENT`/`MONTH`), `installments`/`payed` ≥ 0 (para `INSTALLMENT`, `installments > 0` e `payed <= installments`), `value` ≥ 0,01, `title` obrigatório, `accountId` opcional, `status` opcional (padrão `ACTIVE`), `creditCardId` opcional (despesa de cartão apenas na mesma conta; sem cartão é permitido e não falha).
- `PUT` exige `day`/`title`/`value` e aceita demais campos, incluindo `clearCreditCard`; categoria/cartão só podem mudar enquanto `PENDING`; rejeita `DELETED`. `DELETE` remove ocorrências pendentes associadas e marca `DELETED`.
- Criação/materialização: gera as ocorrências previstas (mensais ou parcelas) como transações; confirmação (`/confirm`, somente `PENDING`, valor opcional > 0) marca a ocorrência do mês corrente como `OK` sem alterar o template; para `INSTALLMENT` incrementa `payed` e vira `PAYED` ao atingir o total.

## Transferências

- `POST /finances/transfers`, `GET /finances/transfers/{transferId}`, `PUT /finances/transfers/{transferId}`, `DELETE /finances/transfers/{transferId}`.
- Corpo: `fromAccountId`/`toAccountId` (opcionais em legado, até 80), `value` ≥ 0,01, `date` (`LocalDate`), `title` até 255. Contas precisam ser diferentes, ambas acessíveis e em BRL.
- Cria um par de transações `TRANSFER` com o mesmo `transferId` aleatório: saída (`income=false`) na origem e entrada (`income=true`) no destino, ambas `OK`. `PUT`/`DELETE` atualizam/apagam ambos os lados; `GET` valida exatamente duas pernas `OK` e acesso às contas. Resposta `TransferResponse`: `transferId`, `fromAccountId`, `toAccountId`, `value`, `date`, `title`, `status`, ids das transações de saída/entrada.

## Cartões e faturas

- `GET /finances/cards?accountId=`, `GET /finances/cards/{cardId}`, `POST /finances/cards`, `PUT /finances/cards/{cardId}`, `DELETE /finances/cards/{cardId}`.
- `POST /finances/cards`: `accountId`, `name` obrigatório, `cardLimit` ≥ 0 opcional, `closingDay` e `dueDay` (1..31), `initialBalance` ≥ 0 opcional — gera despesa `CARD` confirmada de "Saldo inicial do cartão" para a data atual.
- `GET /finances/cards/{cardId}/invoices`; `POST /finances/cards/{cardId}/invoices/{invoiceMonth}/payments`; `DELETE /finances/cards/{cardId}/invoices/{invoiceMonth}/payments/{paymentId}`.
- Compras no cartão são despesas (`CARD`) e compõem a fatura pelo ciclo (`closingDay`/`dueDay`); faturas têm status `OPEN`, `PARTIAL` ou `PAID`. Pagamento exige `value` > 0, data, valor ≤ saldo restante (e > 0), não pode haver compras de cartão pendentes no ciclo, e cria transação `INVOICE_PAYMENT`. Alterar ciclo é bloqueado se houver pagamentos ativos na fatura; excluir cartão é bloqueado se houver recorrência ativa vinculada ou saldo de fatura em aberto. Somente o dono da conta gerencia cartões.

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
- `GET /finances/dashboard/projection?accountId={id}&days=30|90|180` — projeção de fluxo de caixa. Retorna série diária, saldo projetado, itens confirmados/recorrentes, estimativas variáveis e nível de confiança. O saldo base usa saldo de abertura e transações `OK` até hoje. Recorrências mensais e parcelas ativas são previstas pelo dia cadastrado; transações futuras vinculadas à recorrência substituem a ocorrência daquele mês. Entradas e saídas variáveis usam médias dos seis meses completos anteriores, excluindo lançamentos já associados a recorrências, distribuídas pelos dias do mês. A confiança é `LOW` (<6 transações históricas variáveis), `MEDIUM` (6–23) ou `HIGH` (24+). A série é uma estimativa, não altera o saldo realizado. O horizonte aceita apenas 30, 90 ou 180 dias.

`month` combinado com `days` usa `DashboardHorizon` para estender o horizonte até o fim do mês. Limitações conhecidas: `CashflowProjection` usa compras `CARD` no histórico variável e projeta faturas no futuro (validar semântica contábil); pagamento de fatura com data futura ainda é aceito.

## Preferências

- `GET /finances/preferences` e `PUT /finances/preferences` — corpo `{ "showBusinessAccount": true|false, "currency": "BRL" }` (`showBusinessAccount` obrigatório; moeda suportada `BRL`). Preferência não cria conta nem concede acesso.

## Endpoints internos (`/internal/assistant`)

Usados pelo serviço `assistant` (somente leitura), autenticados por `X-Internal-Token` comparado em tempo constante com `finances.internal-token` (`INTERNAL_TOKEN`), com o usuário em `X-User-ID` e validação de acesso à conta. Bloqueados no gateway (404) e ocultos do OpenAPI:

- `GET /internal/assistant/snapshot?accountId={id}&month=YYYY-MM` — visão consolidada da conta/período.
- `GET /internal/assistant/transactions?accountId={id}&from=YYYY-MM-DD&to=YYYY-MM-DD&category=&limit=40` — lançamentos (`limit` 1..50, padrão 40).
- `GET /internal/assistant/reports?accountId={id}&months=6` — relatório mensal (`months` 3..12, padrão 6).

## Saúde e testes

- `GET /finances/ping` → `pong`.
- Banco `finances` com migrações Flyway; a purga LGPD apaga membros, contas, transações, recorrências, cartões, metas, categorias, auditoria de importação e preferências (com trava para conta compartilhada com membro ativo).
- Testes: `mvn -pl finances -am test`.
