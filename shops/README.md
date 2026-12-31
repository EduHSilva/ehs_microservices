# Shops API: compras, preços e integração com o Finanças

Serviço Java/Spring Boot do app **Compras** (`AppScope.SHOPS`, role `SHOPS`, banco `shops`, porta `9292`).
Autenticação delegada ao `gateway`: o serviço confia em `X-User-ID`/`X-User-Roles` e isola todos os dados por `user_id`; não há `X-Internal-Token` exposto nem rotas internas de entrada.

## Configuração

- `SPRING_DATASOURCE_*` para o PostgreSQL do banco `shops` (Flyway em `db/migration/V1__init.sql`; `ddl-auto=validate`).
- `FINANCES_SERVICE_URL` (padrão `http://localhost:8989`; compose `http://finances:8989`) e `INTERNAL_TOKEN` (`shops.internal-token`) para a integração com o Finanças via `/internal/finance/**`.
- `SERVER_URL` para o `swagger-url` do Eureka, `SENTRY_DSN` opcional, `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE`.
- Testes usam H2 em memória (`application-test.properties`) e mocks do cliente do Finanças; não dependem de Docker/Finanças.

## Modelo e regras

- IDs são UUIDs; datas de compra são `LocalDate` (`YYYY-MM-DD`) e timestamps são ISO-8601 (`Instant`).
- Tabelas: `products` (nome único por usuário, unidade padrão `un`, categoria padrão `Outros`), `pending_items`, `purchase_lists`, `purchase_items` e `finance_settings` (uma por usuário).
- Catálogo padrão de 52 produtos é semeado de forma lazy na primeira leitura/escrita de produtos, pendências ou listas do usuário.
- Lista pendente ordenada por nome do produto (case-insensitive). Adicionar pendência encontra ou cria o produto pelo nome (trim + case-insensitive), reaproveitando o existente.
- Concluir pendência (`POST /pending-items/{id}/conclude`) remove a pendência, usa a lista do dia (`date` igual) ou cria `Compra dd/MM/yyyy`, e insere o item com `purchasedAt = date`; tudo na mesma transação.
- Listas ordenadas por data DESC, criação DESC. Totais: `quantity * unitPrice` somados e arredondados em 2 casas (`HALF_UP`).
- Visão de preços por produto: `purchaseCount`, `lastPrice`/`previousPrice` (compras mais recentes primeiro), `minPrice`, `maxPrice`, `avgPrice`; filtro `query` por nome (case-insensitive); inclui produtos sem compras (`purchaseCount=0`, preços nulos). Histórico ordenado por `purchasedAt DESC`.
- Exclusão de lista remove itens e lista; se a lista já foi sincronizada com o Finanças, exclui a despesa correspondente primeiro (falha do Finanças aborta com 502/503 e mantém a lista).

## Endpoints

Todos retornam `DefaultResponse` (`message`, `data`, `links` opcional). Rotas sob o prefixo do gateway `/shops`:

| Método | Rota | Descrição |
| --- | --- | --- |
| GET | `/ping` | `pong` (público) |
| GET | `/products` | Produtos com último preço |
| GET | `/products/price-overview?query=` | Estatísticas de preços por produto |
| GET | `/products/{id}` | Produto com último preço |
| GET | `/products/{id}/price-history` | Histórico de preços do produto |
| GET | `/pending-items` | Lista pendente |
| POST | `/pending-items` | Adiciona pendência `{name, unit?, category?, quantity}` (201) |
| PUT | `/pending-items/{id}` | Atualiza quantidade `{quantity}` |
| DELETE | `/pending-items/{id}` | Remove pendência |
| POST | `/pending-items/{id}/conclude` | Conclui `{unitPrice, date}` em lista do dia (201) |
| GET | `/purchase-lists` | Listas com `itemCount`, `total` e status de sincronização |
| GET | `/purchase-lists/{id}` | Lista |
| PUT | `/purchase-lists/{id}` | Atualiza `{title, date, store?, notes?}` e ressincroniza |
| DELETE | `/purchase-lists/{id}` | Remove lista (e despesa no Finanças) |
| GET | `/purchase-lists/{id}/items` | Itens da lista |
| PUT | `/purchase-lists/{listId}/items/{itemId}` | Atualiza `{quantity, unitPrice, purchasedAt}` e ressincroniza |
| DELETE | `/purchase-lists/{listId}/items/{itemId}` | Remove item e ressincroniza |
| POST | `/purchase-lists/{id}/finance-sync/retry` | Reprocessa a sincronização (409 sem configuração/lista vazia) |
| GET | `/finance-settings` | Configuração atual `{syncEnabled, accountId, categoryId}` |
| PUT | `/finance-settings` | Salva/valida configuração; ativar exige conta e categoria de saída |
| GET | `/finance-settings/accounts` | Contas próprias do Finanças (PF/PJ; garante PF padrão) |
| GET | `/finance-settings/categories` | Categorias de saída do Finanças |

Validações principais: quantidade `> 0` com até 3 casas; preços `>= 0` com até 2 casas; título obrigatório (até 255); `store` até 255; `notes` até 1000; erros de validação → 400, não encontrado/outro usuário → 404.

## Integração Compras → Finanças

- Cada lista gera/atualiza uma **despesa** (`income=false`) no Finanças com `importKey = shops-list-{listId}`, `importSource = SHOPS`, valor = total da lista, título = título da lista, `executionDate` = data da lista, na conta própria e categoria de saída configuradas no app.
- Status na lista: `NONE` (sem despesa), `SYNCED` (`financeTransactionId`, `financeSyncedAt`, `financeAccountId`), `FAILED` (`financeSyncError` até 500 chars) e `SKIPPED` (integração ausente/desativada). Alterações locais continuam funcionando mesmo com `FAILED`; use o retry para reenviar.
- Troca de conta configurada: a despesa da conta antiga é excluída de forma idempotente antes de criar/atualizar na nova conta. Lista sem total (> 0) exclui a despesa existente e limpa os campos de sincronização.
- Erros do Finanças são mapeados pelo cliente HTTP: 401/403 → 502, 402 → 409, 4xx → mesmo status, 503 → 503, demais 5xx → 502; sem `INTERNAL_TOKEN`/URL configurada → 503. Tokens e URLs não aparecem em logs, respostas ou OpenAPI.
- Sem gate de plano próprio no Compras: a conta/categoria precisam existir no Finanças; a conta PF padrão é criada lazy pela listagem interna de contas.

## LGPD

`db/lgpd_purge.sql` define `lgpd_purge_user(uuid, text)` com drift check de colunas de dono/FKs e apaga, em ordem: `purchase_items` → `pending_items` → `purchase_lists` → `products` → `finance_settings`, retornando contagens. O installer aplica a função no boot (`@Profile("!test")`, só PostgreSQL) e `LgpdPurgeCoverageTest` valida cobertura do schema.

## Saúde e testes

- `GET /shops/ping` → `pong` (via gateway); actuator em `/actuator/health` (bloqueado no nginx de produção).
- `mvn -pl shops -am test` (unidade/controller com mocks, context load H2 e cobertura LGPD).
