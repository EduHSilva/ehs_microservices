# Payments

Serviço de pagamentos do EHS: **links de pagamento avulsos do Stripe** para os orçamentos (fluxo orquestrado pelo `budgets`, com **Stripe Connect Express + destination charge** e taxa estimada embutida), **fundação de assinaturas** (catálogo de planos, Checkout/Portal do Stripe, webhooks de assinatura/fatura, entitlements internos e administração de assinaturas) e **créditos avulsos de Estudos** (R$ 5,00 por link de pagamento, com callback interno ao `study`).

## Estado atual

- Porta `8282`; banco `payments` (PostgreSQL, Flyway `V1__init.sql` + `V2__payment_links.sql` + `V3__subscriptions.sql` + `V4__connect_accounts.sql` + `V5__study_credit_purchases.sql`, `ddl-auto=validate`); registrado no Eureka.
- Tabelas:
  - `payment_links` e `payment_webhook_events` (links avulsos dos orçamentos e idempotência de webhooks — compartilhada entre links, assinaturas e Connect). `payment_links` guarda `base_amount_cents`, `fee_amount_cents`, `amount_cents = base + fee` e `stripe_account_id` (conta conectada dona do recebimento).
  - `connected_accounts` (uma conta Stripe Connect Express por usuário: id opaco da conta, status de charges/payouts/onboarding, requisitos pendentes, motivo de bloqueio, país e e-mail; nenhum dado bancário/cartão).
  - `plans` (catálogo `FINANCES`/`BUDGETS`/`ALL`, preços em centavos por ciclo, `trial_days`, `entitled_apps`; seed no boot via `PlanCatalogSeeder`, também no perfil `test`).
  - `stripe_customers` (mapa 1:1 `user_id` ↔ `stripe_customer_id`).
  - `subscriptions` (usuário, plano, ciclo, status, ids opacos do Stripe, datas de período/carência/trial, `cancel_at_period_end`, id/expiração da sessão de checkout).
  - `study_credit_purchases` (compras de crédito avulso de Estudos: `user_id`, link/URL do Stripe, valor fixo em centavos BRL, status `PENDING`/`PAID`/`EXPIRED`/`CANCELED`, `paid_at`).
- **Nenhum dado de cartão** é recebido, armazenado ou trafegado (checkout, onboarding e portal são hospedados pelo Stripe); não há payload completo do Stripe no banco, apenas metadados/ids/status/datas e ids de eventos processados.
- `GET /` → texto `"Payment service on"` (via gateway: `GET /payments/`); `GET /actuator/health` expõe `health,info,metrics,loggers,logfile`.
- Sem `STRIPE_SECRET_KEY`/`STRIPE_WEBHOOK_SECRET` o serviço sobe e health/ping funcionam; geração de link, webhook principal, checkout, portal e ações administrativas no Stripe respondem **503**. `GET /connect/account` funciona (retorna status vazio + taxa configurada); `POST /connect/onboarding`/`dashboard` respondem **503** sem `STRIPE_SECRET_KEY`; `POST /webhooks/stripe/connect` responde **503** sem `STRIPE_CONNECT_WEBHOOK_SECRET`. `GET /plans`, `GET /subscriptions/me`, `GET /internal/entitlements` e `GET /admin/subscriptions` continuam funcionando.

## Arquitetura do fluxo

### Links de pagamento (orçamentos) com Stripe Connect

```
prestador -> gateway -> payments GET /payments/connect/account
prestador -> gateway -> payments POST /payments/connect/onboarding -> Stripe Account Link (Express)
Stripe -> payments POST /payments/webhooks/stripe/connect (account.updated / account.application.deauthorized)
frontend -> budgets POST /budgets/{id}/payment-link
budgets -> payments POST /internal/payment-links (X-Internal-Token)
payments -> Stripe API (Payment Link BRL na conta da plataforma com transfer_data para a conta conectada; 1 item base + 1 item taxa estimada)
Stripe -> payments POST /payments/webhooks/stripe (eventos do checkout do link da plataforma)
payments -> budgets POST /internal/budgets/payment-status (X-Internal-Token)
```

- O Payment Link pertence à conta da plataforma e usa **destination charge** com `transfer_data[destination]` e `transfer_data[amount]` igual ao valor base: o valor base é repassado à **conta Stripe Connect Express do prestador**, enquanto a conta da plataforma retém a parcela da taxa embutida para cobrir a taxa do Stripe. O link aceita **cartão e Pix** e embute a estimativa de taxa de cartão como item separado no valor total, para o prestador receber o valor cheio do orçamento (ver “Taxa embutida” abaixo).

### Créditos avulsos de Estudos

```
frontend -> gateway -> study POST /study/credits/purchase (X-User-ID)
study -> payments POST /internal/study/credit-purchases (X-Internal-Token)
payments -> Stripe API (Payment Link BRL fixo 500 centavos, quantidade 1)
Stripe -> payments POST /payments/webhooks/stripe (público no gateway)
payments -> study POST /internal/study/credits/confirm (X-Internal-Token, idempotente)
```

### Assinaturas

```
frontend -> gateway -> payments POST /payments/subscriptions/checkout (X-User-ID/X-User-Roles do JWT)
payments -> Stripe Customer (mapa stripe_customers) + Checkout Session mode=subscription
Stripe -> payments POST /payments/webhooks/stripe (assíncrono, público)
payments -> Stripe API (re-busca estado canônico da assinatura a cada evento)
apps -> payments GET /internal/entitlements?userId= (X-Internal-Token)
frontend -> gateway -> payments GET /payments/subscriptions/me | POST /payments/subscriptions/portal
ADMIN -> gateway -> payments /payments/admin/subscriptions...
```

## Endpoints

Rotas internas (`/internal/**`) não são expostas pelo gateway (404). Todas exigem `X-Internal-Token` igual a `INTERNAL_TOKEN` (comparação em tempo constante; token ausente/errado/blank → **403** `{"message":"Acesso interno não autorizado"}`).

Rotas de usuário (`/plans*`, `/subscriptions*`, `/connect*`) exigem `X-User-ID` com UUID válido; rotas ADMIN (`/admin*`) exigem `X-User-ID` e `X-User-Roles` contendo `ADMIN` (separado por vírgula, case-insensitive). Sem `X-User-ID`/UUID inválido → **401** `{"message":"Não autenticado"}`; sem `ADMIN` em `/admin` → **403** `{"message":"Acesso restrito a administradores"}`. No gateway, o JWT é validado e o gateway injeta `X-User-ID`/`X-User-Roles` (headers forjados pelo cliente são removidos); o `payments` revalida os headers como segunda camada e **nunca aceita `userId` do corpo/query em rotas de usuário**. Em `/admin/subscriptions`, `userId` é apenas filtro de consulta e a autorização continua sendo pelo `X-User-Roles`.

### Stripe Connect (recebimento do prestador via Connect)

- `GET /connect/account` (usuário autenticado; externo `/payments/connect/account`) — status da conta Connect do usuário. Se não existir conta, retorna status vazio sem criar. Se existir, tenta atualizar o estado no Stripe em best-effort (falha mantém o último estado conhecido) e devolve:
  ```json
  {
    "accountExists": true,
    "ready": true,
    "chargesEnabled": true,
    "payoutsEnabled": true,
    "detailsSubmitted": true,
    "requirementsDue": [],
    "disabledReason": null,
    "country": "BR",
    "cardFeePercent": 3.99,
    "cardFeeFixedCents": 39
  }
  ```
  `ready` = `chargesEnabled` (conta apta a receber links). Sem conta: `accountExists=false`, demais booleanos `false`, `requirementsDue=[]`, `country=null`, taxa configurada.
- `POST /connect/onboarding` (usuário autenticado; externo `/payments/connect/onboarding`) — cria a conta Express na primeira chamada (e-mail do `users` em best-effort; país de `PAYMENTS_CONNECT_COUNTRY`; capabilities `card_payments`, `pix_payments` e `transfers`) e gera um novo link de onboarding do Stripe. Resposta `200`: `{ "url": "https://connect.stripe.com/..." }` (não logada). Sem `STRIPE_SECRET_KEY` → **503**; falha do Stripe → **502**.
- `POST /connect/dashboard` (usuário autenticado; externo `/payments/connect/dashboard`) — gera link de login no painel Express do prestador para gerenciar recebimentos/saques. Resposta `200`: `{ "url": "..." }`. Sem conta Connect → **404** `Conta de recebimento ainda não cadastrada`; sem chave Stripe → **503**; falha do Stripe → **502**.
- As rotas `/connect/**` são autenticadas no gateway (não públicas) e o `payments` exige `X-User-ID`; o usuário só acessa a própria conta (uma conta por usuário).

### Links de pagamento e webhook

- `POST /internal/payment-links` — cria/reaproveita link de pagamento para um orçamento.
  Corpo: `{ "budgetId": uuid, "userId": uuid, "approvalToken": uuid?, "clientName": string?, "clientEmail": string?, "amountCents": >0, "currency": "BRL", "description": string?, "returnUrl": url? }`. `amountCents` é o **valor base** do orçamento (o `payments` calcula a taxa embutida e o total).
  - Moeda normalizada em maiúsculas; apenas `BRL` é aceito; campos têm limites de tamanho e `returnUrl` exige `http/https`.
  - Exige conta Connect pronta para o usuário: sem conta → **409** `Cadastre seus recebimentos no Stripe em Configurações > Pagamentos antes de gerar links de pagamento`; conta não pronta (`chargesEnabled=false`) → **409** `Conclua o cadastro de recebimentos no Stripe em Configurações > Pagamentos para gerar links de pagamento`.
  - Idempotente por orçamento/usuário: se existe link `ACTIVE`, devolve o mesmo link sem chamar o Stripe; se existe `PAID`, responde **409**; links anteriores `CANCELED`/`EXPIRED` são desativados no Stripe em best-effort e um novo `ACTIVE` é criado.
  - **Taxa embutida (gross-up)**: `total = ceil((base + fixo) / (1 - percentual/100))` em centavos, com `fee = total - base`. Padrão `3.99%` + `39` centavos (`PAYMENTS_CONNECT_FEE_PERCENT`/`PAYMENTS_CONNECT_FEE_FIXED_CENTS`; ambos `0` desligam a taxa). O Payment Link é criado na conta da plataforma com `transfer_data[destination]` apontando para a conta conectada e `transfer_data[amount]` igual ao valor base, com item base + item “Taxa de pagamento (cartão)” (quando `fee > 0`), métodos `card` e `pix`, quantidade 1.
  - Resposta (`200`): `{ "id", "budgetId", "stripePaymentLinkId", "url", "amountCents", "baseAmountCents", "feeAmountCents", "currency", "status", "paidAt", "createdAt" }` (`amountCents = baseAmountCents + feeAmountCents`).
  - Falha de configuração do Stripe → **503**; erro/indisponibilidade do Stripe → **502** (mensagem genérica, sem detalhes internos).
- `GET /internal/payment-links?budgetId=&userId=` — devolve o link mais recente do orçamento/usuário (com status atual) ou **404** se não houver.
- `POST /internal/study/credit-purchases` — cria/reaproveita a compra de crédito avulso de Estudos (chamada pelo `study`).
  Corpo: `{ "userId": uuid, "returnUrl": url? }` (`returnUrl` opcional, `http/https`, até 2048 caracteres).
  - Valor fixo `payments.study-credit-amount-cents` (padrão `500` centavos) em `BRL`, produto `"Crédito de estudo"`.
  - Idempotente por usuário/status: se existe compra `PENDING` do usuário, devolve a mesma compra/link **sem chamar o Stripe**; `PAID`/`EXPIRED`/`CANCELED` não são reaproveitados (uma nova compra gera novo link).
  - Resposta (`200`): `{ "id", "userId", "stripePaymentLinkId", "url", "amountCents", "currency", "status", "paidAt", "createdAt" }`.
  - Sem Stripe configurado → **503**; erro do Stripe → **502**; corpo inválido → **400**; rota não exposta no gateway (404) e exige `X-Internal-Token`. A URL do link não é logada.
- `POST /webhooks/stripe` — webhook público da plataforma (externo via gateway: `POST /payments/webhooks/stripe`). Recebe o corpo cru e `Stripe-Signature` assinado com `STRIPE_WEBHOOK_SECRET`. Trata assinaturas/faturas, links de pagamento da plataforma (destination charges, sem `account` no evento), links legados sem conta conectada e créditos avulsos de Estudos.
- `POST /webhooks/stripe/connect` — webhook público do **Stripe Connect** (externo via gateway: `POST /payments/webhooks/stripe/connect`). Recebe o corpo cru e `Stripe-Signature` assinado com `STRIPE_CONNECT_WEBHOOK_SECRET`. Segredo ausente → **503**; assinatura inválida/ausente → **400**; evento processado/ignorado → **200** (`{"received":true}`).
  - **Eventos de conta conectada**: `account.updated` atualiza `charges_enabled`, `payouts_enabled`, `details_submitted`, requisitos pendentes, motivo de bloqueio, país e e-mail; `account.application.deauthorized` (ou conta deletada no evento) marca a conta como desconectada (`chargesEnabled=false`, `payoutsEnabled=false`, `requirementsDue=[]`, `disabledReason="Conta desconectada"`). Eventos de conta de outra conta desconhecida são ignorados (200); idempotência por `event_id`.
  - **Eventos de link de pagamento** (`checkout.session.completed`, `checkout.session.async_payment_succeeded`, `checkout.session.expired`, `checkout.session.async_payment_failed`): localizam o link pelo `stripePaymentLinkId` e, quando o evento traz `account`, só aplicam se ele for **igual** ao `stripe_account_id` do link (evita evento de outra conta conectada); eventos de destination charge da plataforma chegam sem `account` e são aceitos pelo webhook principal. Seguem as mesmas regras de status/valor/moeda/callback do webhook principal abaixo.
  - **Eventos de crédito de estudo**: quando o `payment_link` do evento pertence a uma linha de `study_credit_purchases`, `checkout.session.completed` pago ou `async_payment_succeeded` marca a compra como `PAID`, desativa o link Stripe em best-effort e chama o `study` (`POST /internal/study/credits/confirm` com `{purchaseId, userId, amountCents, currency, paidAt}`, `X-Internal-Token`); confere valor (`amount_total` == `amount_cents`) e moeda (`BRL`), e divergência/ausência **não** credita nem altera o status. Se o callback ao `study` falhar, a compra permanece `PAID`, o evento **não** é gravado como processado e a resposta é **500** para o Stripe reenviar; o retry reenvia o callback (o `study` credita de forma idempotente por `purchaseId`). `checkout.session.expired` marca `EXPIRED` e `async_payment_failed` marca `CANCELED` (somente a partir de `PENDING`), desativando o link no Stripe em best-effort, sem callback ao `study`. Links desconhecidos continuam sendo registrados como processados.
- Regras dos eventos de link de pagamento (aplicam-se aos dois endpoints de webhook):
  - Assinatura inválida/ausente → **400**; segredo não configurado → **503**; evento processado ou ignorado com sucesso → **200** (`{"received":true}`).
  - **Eventos de link de pagamento**: `checkout.session.completed` só marca o link como `PAID` quando `payment_status=paid` (e sem assinatura no evento); `checkout.session.async_payment_succeeded` também marca `PAID`. Ao marcar `PAID`, o link Stripe é desativado em best-effort para evitar nova cobrança. `checkout.session.expired` (com `payment_link` no objeto) marca o link `ACTIVE` como `EXPIRED` e `checkout.session.async_payment_failed` marca como `CANCELED`. Confere valor (`amount_total` — total com taxa) e moeda quando presentes no evento de `PAID`; divergência não marca `PAID`. Se o evento trouxer conta conectada (`account`), ela precisa corresponder ao `stripe_account_id` do link; eventos da plataforma sem `account` são aceitos para links de destination charge.
  - **Eventos de assinatura/fatura**: `checkout.session.completed` com `subscription`, `checkout.session.expired` de sessão de assinatura (sem `payment_link`), `customer.subscription.created/updated/deleted`, `invoice.paid`, `invoice.payment_failed` são encaminhados ao fluxo de assinaturas: o `payments` re-busca o estado canônico da assinatura no Stripe (`retrieveSubscription`), aplica o status local, vincula a assinatura à linha `PENDING` do checkout (por `stripe_checkout_session_id`, ou reaproveita `PENDING` do mesmo usuário/plano/ciclo ainda sem vínculo) ou cria a linha a partir de metadata (`userId`, `planCode`, `cycle`) / mapa `stripe_customers` / price id configurado. `checkout.session.expired` de checkout de assinatura marca a linha `PENDING` correspondente como `CANCELED` (sem re-buscar o Stripe).
  - Link desconhecido ou tipo de evento não tratado é registrado como processado e responde **200**; eventos `EXPIRED`/`CANCELED` para links que não estão mais `ACTIVE` são ignorados (o status não é rebaixado).
  - Evento reproduzido (`event_id` já em `payment_webhook_events`) → **200 sem efeito**.
  - Ao marcar `PAID`, `EXPIRED` ou `CANCELED` em link de pagamento, chama o `budgets` (`POST /internal/budgets/payment-status`) com `{budgetId, paymentLinkId, paymentStatus, paidAt}` (`paidAt` só em `PAID`). Se o callback falhar, o evento **não** é gravado como processado e a resposta é **500** para o Stripe reenviar; o retry reenvia o callback e só então grava o evento. Em `EXPIRED`/`CANCELED` o link do Stripe também é desativado em best-effort (na conta conectada do link).
  - Em eventos de assinatura, o `event_id` só é gravado depois de o processamento local concluir; falha ao re-buscar/aplicar no Stripe devolve **502/503** e o Stripe reenvia. O estado local é sempre derivado do estado canônico re-buscado no Stripe, nunca do payload do evento.
  - Timeouts curtos (~5 s) nas chamadas ao Stripe/budgets/users.
- Job agendado de expiração (`@Scheduled`): procura links `ACTIVE` criados há mais que `PAYMENTS_LINK_TTL_DAYS` (padrão 7 dias; `<= 0` desliga) a cada `PAYMENTS_EXPIRATION_CHECK_INTERVAL_MS` (padrão 300000 = 5 min), notifica o `budgets` com `EXPIRED`, marca o link como `EXPIRED` e desativa o link no Stripe em best-effort (na conta conectada). Se o callback falhar, o link permanece `ACTIVE` para nova tentativa no próximo ciclo; um link que falhar não impede os demais. No mesmo ciclo, compras de crédito de estudo `PENDING` mais antigas que o mesmo TTL são marcadas `EXPIRED` (com desativação do link em best-effort); falha em uma compra mantém `PENDING` para o próximo ciclo.

### Assinaturas — catálogo, checkout, portal e "me"

- `GET /plans` (usuário autenticado) — lista o catálogo ativo ordenado (`FINANCES`, `BUDGETS`, `ALL`). Resposta `200`:
  ```json
  [
    {
      "code": "FINANCES",
      "name": "Finanças",
      "description": "Finanças pago: contas e cartões ilimitados, convites, transferências e importação de extrato.",
      "trialDays": 3,
      "entitledApps": ["FINANCES"],
      "prices": {
        "MONTHLY": { "priceCents": 2000, "currency": "BRL" },
        "QUARTERLY": { "priceCents": 5700, "currency": "BRL" },
        "YEARLY": { "priceCents": 21600, "currency": "BRL" }
      }
    }
  ]
  ```
  Catálogo seed: `FINANCES` R$ 20,00 / R$ 57,00 / R$ 216,00 (concede `FINANCES`); `BUDGETS` R$ 30,00 / R$ 85,50 / R$ 324,00 (concede `FINANCES`,`BUDGETS`); `ALL` R$ 60,00 / R$ 171,00 / R$ 648,00 (concede `FINANCES`,`BUDGETS`,`FITNESS`; `STUDY` fica fora). `trialDays` vem do catálogo (padrão global 3 via `PAYMENTS_TRIAL_DAYS`). Erros: **401** sem identidade.
- `POST /subscriptions/checkout` (usuário autenticado) — cria uma Checkout Session `mode=subscription` para o usuário do header.
  Corpo (`application/json`): `{ "planCode": "FINANCES|BUDGETS|ALL", "cycle": "MONTHLY|QUARTERLY|YEARLY" }`. `planCode`/`cycle` são trim + case-insensitive.
  Resposta `200`: `{ "sessionId": "cs_...", "url": "https://checkout.stripe.com/..." }` (a URL é devolvida uma única vez ao frontend e nunca vai para log/erro/OpenAPI).
  Regras/erros:
  - Corpo ausente/inválido, `planCode` ou `cycle` desconhecido → **400** (`Requisição inválida` / `planCode inválido` / `cycle inválido`); plano inexistente/inativo → **400** `Plano indisponível`.
  - Price ID do plano/ciclo não configurado (`STRIPE_PRICE_*` vazio) ou Stripe sem chave → **503**.
  - Usuário com assinatura efetivamente elegível (`TRIALING`/`ACTIVE`/`GRACE`) → **409** `Usuário já possui assinatura ativa`.
  - Usuário com checkout `PENDING` ainda não expirado → **409** `Usuário já possui checkout pendente`; `PENDING` expirado é marcado `CANCELED` e substituído.
  - Reutiliza o Stripe Customer do mapa `stripe_customers`; se não existir, cria no Stripe (e-mail/username buscados em `users` em best-effort) e grava o mapa. Falha/invalidez do Stripe → **502**.
  - Persiste linha `PENDING` com `stripe_checkout_session_id` e `checkout_expires_at` (expiração da sessão; fallback agora + 24 h).
- `POST /subscriptions/portal` (usuário autenticado) — abre o Billing Portal do Stripe para gerenciar cartão/cancelamento/notas. Sem corpo.
  Resposta `200`: `{ "url": "https://billing.stripe.com/..." }`.
  Erros: **404** `Nenhum cliente de pagamento encontrado para o usuário` (sem mapa `stripe_customers`), **503** Stripe/portal não configurado, **502** falha ou resposta inválida do Stripe.
- `GET /subscriptions/me` (usuário autenticado) — resumo da assinatura mais recente + entitlements efetivos. Resposta `200`:
  ```json
  {
    "userId": "uuid",
    "admin": false,
    "subscription": {
      "planCode": "BUDGETS",
      "planName": "Orçamentos",
      "cycle": "MONTHLY",
      "status": "ACTIVE",
      "currentPeriodStart": "2026-01-01T00:00:00Z",
      "currentPeriodEnd": "2026-02-01T00:00:00Z",
      "graceUntil": null,
      "cancelAtPeriodEnd": false,
      "trialEnd": "2026-01-04T00:00:00Z"
    },
    "apps": { "FINANCES": { "...": "..." }, "BUDGETS": { "...": "..." }, "FITNESS": { "...": "..." } }
  }
  ```
  `subscription` é `null` se o usuário nunca teve assinatura; caso contrário é a linha mais recente (por `created_date`), com `status` **efetivo** (ver regras). `admin=true` quando `X-User-Roles` contém `ADMIN`. Não expõe ids do Stripe (customer/subscription), URLs nem segredos. Erros: **401** sem identidade.

### Entitlements interno

- `GET /internal/entitlements?userId=<uuid>` — rota interna (gateway responde 404; exige `X-Internal-Token`; token ausente/errado → **403**). `userId` ausente ou inválido → **400** `{"message":"Requisição inválida"}`.
  Resposta `200` (sem envelope): `{ "userId": "uuid", "apps": { ... } }`. Para detectar `ADMIN`, consulta `users` (`GET /internal/profiles?ids=`) em best-effort; se o `users` falhar, trata como usuário comum e decide apenas pelas assinaturas locais.

#### Formato exato do JSON de entitlements por app

Chaves de `apps` sempre presentes (nesta ordem): `FINANCES`, `BUDGETS`, `FITNESS`. `STUDY` **não** é exposto nesta fase. Em cada app: `plan` é `"FREE"` ou `"PAY"`; `features` é mapa `string -> boolean`; `limits` é mapa `string -> inteiro`, onde `null` significa **ilimitado**.

FREE (sem assinatura elegível e não-ADMIN):
```json
{
  "FINANCES": {
    "plan": "FREE",
    "features": {
      "memberInvites": false,
      "transfers": false,
      "statementImport": false,
      "unlimitedAccounts": false,
      "unlimitedCards": false
    },
    "limits": { "accountsPf": 1, "accountsPj": 1, "cardsPerAccount": 1 }
  },
  "BUDGETS": {
    "plan": "FREE",
    "features": { "financesIntegration": false },
    "limits": {}
  },
  "FITNESS": {
    "plan": "FREE",
    "features": { "unlimitedStudents": false, "unlimitedLibrary": false },
    "limits": { "activeStudents": 10, "workoutTemplates": 5, "mealTemplates": 5 }
  }
}
```

PAY (app coberto por assinatura elegível ou ADMIN):
```json
{
  "FINANCES": {
    "plan": "PAY",
    "features": {
      "memberInvites": true,
      "transfers": true,
      "statementImport": true,
      "unlimitedAccounts": true,
      "unlimitedCards": true
    },
    "limits": { "accountsPf": null, "accountsPj": null, "cardsPerAccount": null }
  },
  "BUDGETS": {
    "plan": "PAY",
    "features": { "financesIntegration": true },
    "limits": {}
  },
  "FITNESS": {
    "plan": "PAY",
    "features": { "unlimitedStudents": true, "unlimitedLibrary": true },
    "limits": { "activeStudents": null, "workoutTemplates": null, "mealTemplates": null }
  }
}
```

Quais apps ficam `PAY`: `FINANCES` → `FINANCES`; `BUDGETS` → `FINANCES` e `BUDGETS`; `ALL` → `FINANCES`, `BUDGETS` e `FITNESS`. Se houver mais de uma assinatura elegível, vale a união dos apps (não há soma de limites). Usuário com `ADMIN` (em `X-User-Roles` ou, na rota interna, no perfil de `users`) recebe os 3 apps em `PAY`, sem precisar de assinatura. Assinaturas `PENDING`/`CANCELED` (ou `GRACE` expirada, ou `TRIALING`/`ACTIVE` com `cancel_at_period_end` e período já encerrado) não concedem nada. Os limites/features de produto (bloqueios reais no finances/budgets/fitness) são fase 2.

### Assinaturas — ADMIN

Todas exigem `X-User-ID` + `X-User-Roles` com `ADMIN` (**401** sem identidade, **403** sem ADMIN).

- `GET /admin/subscriptions?page=&size=&status=&planCode=&cycle=&userId=` — lista paginada, ordenada por `created_date` desc.
  - `page` padrão `0` (`< 0` → **400**); `size` padrão `20` (limitado a `1..100`; valores fora do intervalo são ajustados); `status` (`PENDING|TRIALING|ACTIVE|GRACE|CANCELED`), `planCode` (`FINANCES|BUDGETS|ALL`) e `cycle` (`MONTHLY|QUARTERLY|YEARLY`) inválidos → **400** (`status inválido` / `planCode inválido` / `cycle inválido`); parâmetro de tipo inválido (`page=abc`, `userId=not-uuid`) → **400** `Requisição inválida`.
  - O filtro `status` usa o **status efetivo** (calculado no momento: `GRACE` expirada e `cancelAtPeriodEnd` com período vencido aparecem como `CANCELED`). `userId` é opcional e apenas filtra.
  - `total` é o total após filtro de status efetivo; `username`/`email` vêm de `users` em best-effort (`null` se indisponível).
  - Resposta `200`: `{ "total": 1, "page": 0, "size": 20, "items": [ AdminSubscriptionResponse ] }`, onde `AdminSubscriptionResponse` = `{ "id", "userId", "username", "email", "planCode", "planName", "cycle", "status", "stripeStatus", "stripeCustomerId", "stripeSubscriptionId", "currentPeriodStart", "currentPeriodEnd", "graceUntil", "cancelAtPeriodEnd", "trialEnd", "createdAt", "updatedAt" }`. `status` é o status efetivo; `stripeStatus` é o status bruto normalizado do Stripe (ex.: `active`, `past_due`).
- `POST /admin/subscriptions/{id}/cancel` — corpo obrigatório `{ "atPeriodEnd": true|false }` (ausente/`null`/JSON inválido → **400** `atPeriodEnd é obrigatório` / `Requisição inválida`).
  - `atPeriodEnd=true`: agenda cancelamento para o fim do período (`cancel_at_period_end=true` no Stripe quando vinculada; em `PENDING` sem vínculo marca localmente `CANCELED` e expira a sessão de checkout em best-effort). A assinatura continua elegível até `currentPeriodEnd`; depois o status efetivo vira `CANCELED`.
  - `atPeriodEnd=false`: cancela imediatamente no Stripe e localmente (`CANCELED`, `cancelAtPeriodEnd=false`, `graceUntil=null`); em `PENDING` sem vínculo apenas marca localmente.
  - Erros: **404** `Assinatura não encontrada`; **409** `Assinatura já está cancelada`; **409** `Assinatura sem vínculo com o Stripe` (linha não-`PENDING` sem `stripe_subscription_id`); **503/502** falha de configuração/Stripe. Resposta `200`: `AdminSubscriptionResponse`.
- `POST /admin/subscriptions/{id}/refund` — reembolsa a última cobrança paga da assinatura no Stripe (localiza a fatura paga mais recente e estorna a charge). Sem corpo. Resposta `200`: `{ "refundId", "chargeId", "paymentIntentId", "amountCents", "currency", "status" }`.
  - Erros: **404** `Assinatura não encontrada`; **409** `Assinatura sem vínculo com o Stripe`; **409** `Nenhuma cobrança paga encontrada para reembolso`; **503/502** Stripe. Não altera o status local diretamente (o eventual evento do Stripe ou um `resync` sincroniza).
- `POST /admin/subscriptions/{id}/resync` — re-busca o estado canônico da assinatura no Stripe e reaplica status/datas/carência localmente (não cria vínculo). Sem corpo. Resposta `200`: `AdminSubscriptionResponse`.
  - Erros: **404** `Assinatura não encontrada`; **409** `Assinatura sem vínculo com o Stripe`; **502** resposta inválida/falha do Stripe; **503** Stripe não configurado.

### Ciclo de vida e status efetivo

- Status armazenados: `PENDING`, `TRIALING`, `ACTIVE`, `GRACE`, `CANCELED`.
- Mapeamento do status Stripe (estado canônico re-buscado): `trialing` → `TRIALING` (limpa carência); `active` → `ACTIVE` (limpa carência); `incomplete` → `PENDING`; `canceled`/`unpaid`/`incomplete_expired`/`paused`/desconhecido → `CANCELED` (limpa carência nos terminais conhecidos).
- `past_due` → `GRACE`: na primeira entrada (`graceUntil` nulo) grava `graceUntil = agora + PAYMENTS_GRACE_DAYS` (padrão 1 dia) se `graceDays > 0`; eventos `past_due` repetidos **não estendem** a carência; se `graceUntil` já venceu → `CANCELED`; `graceDays <= 0` → `CANCELED` direto. `invoice.paid`/`customer.subscription.updated` com `active`/`trialing` re-buscam o estado e limpam a carência.
- `cancelAtPeriodEnd=true` em `TRIALING`/`ACTIVE`: o status efetivo vira `CANCELED` quando `currentPeriodEnd` já passou (a concessão de entitlements para imediatamente).
- `GRACE`: efetivo `GRACE` apenas enquanto `graceUntil` está no futuro; caso contrário `CANCELED`. No banco o status pode permanecer `GRACE` com `graceUntil` vencido até o próximo evento/resync, mas rotas, listagens e entitlements usam sempre o status efetivo.
- Elegibilidade para entitlements: `TRIALING`, `ACTIVE`, `GRACE` (efetivos).

## Configuração

| Variável | Propriedade | Descrição |
| --- | --- | --- |
| `STRIPE_SECRET_KEY` | `stripe.secret-key` | Chave secreta do Stripe. Vazia = link/connect onboarding/dashboard/checkout/portal/refund/cancel/resync/webhook indisponíveis (503). |
| `STRIPE_WEBHOOK_SECRET` | `stripe.webhook-secret` | Segredo do webhook principal `/webhooks/stripe` (assinatura `Stripe-Signature`). Vazio = webhook 503. |
| `STRIPE_CONNECT_WEBHOOK_SECRET` | `stripe.connect-webhook-secret` | Segredo do webhook Connect `/webhooks/stripe/connect` (endpoint separado no painel Stripe). Vazio = webhook Connect 503. |
| `STRIPE_API_BASE` | `stripe.api-base` | Opcional; sobrescreve a base da API Stripe (testes/mock). Vazio = padrão do SDK. |
| `PAYMENTS_CONNECT_COUNTRY` | `payments.connect.country` | País das contas Express (`BR` padrão; precisa ter 2 letras). |
| `PAYMENTS_CONNECT_REFRESH_URL` | `payments.connect.refresh-url` | URL de retorno do onboarding quando o link expira/é interrompido. Vazia = `SERVER_URL/app/budgets/settings/payments?connect=refresh`. |
| `PAYMENTS_CONNECT_RETURN_URL` | `payments.connect.return-url` | URL de retorno do onboarding ao concluir. Vazia = `SERVER_URL/app/budgets/settings/payments?connect=return`. |
| `PAYMENTS_CONNECT_FEE_PERCENT` | `payments.connect.fee-percent` | Percentual estimado da taxa de cartão embutido no link (padrão `3.99`; faixa `0..99.99`; `0` com fixo `0` desliga a taxa). |
| `PAYMENTS_CONNECT_FEE_FIXED_CENTS` | `payments.connect.fee-fixed-cents` | Parte fixa em centavos da taxa estimada embutida (padrão `39` = R$ 0,39; negativo falha o boot). |
| `STRIPE_PRICE_FINANCES_MONTHLY` / `_QUARTERLY` / `_YEARLY` | `stripe.price.finances.monthly/quarterly/yearly` | Price IDs do Stripe do plano `FINANCES` por ciclo. Vazio = checkout desse par responde 503. |
| `STRIPE_PRICE_BUDGETS_MONTHLY` / `_QUARTERLY` / `_YEARLY` | `stripe.price.budgets.monthly/quarterly/yearly` | Price IDs do plano `BUDGETS` por ciclo. |
| `STRIPE_PRICE_FITNESS_MONTHLY` / `_QUARTERLY` / `_YEARLY` | `stripe.price.fitness.monthly/quarterly/yearly` | Price IDs do plano `FITNESS` por ciclo (R$ 50/mês; trimestral/anual com os mesmos descontos gerais). |
| `STRIPE_PRICE_ALL_MONTHLY` / `_QUARTERLY` / `_YEARLY` | `stripe.price.all.monthly/quarterly/yearly` | Price IDs do plano `ALL` por ciclo. |
| `PAYMENTS_GRACE_DAYS` | `payments.grace-days` | Dias de carência após `past_due` (padrão `1`; `<= 0` desliga e vai direto para `CANCELED`). |
| `PAYMENTS_TRIAL_DAYS` | `payments.trial-days` | Dias de trial aplicados aos planos pelo seeder (padrão `3`; `<= 0` sem trial). |
| `SERVER_URL` | `payments.site-base-url` | URL pública base para montar as URLs de retorno padrão (padrão `http://localhost`; barra final removida). |
| `PAYMENTS_CHECKOUT_SUCCESS_URL` | `payments.checkout-success-url` | URL de sucesso do Checkout (opcional). Vazia = `SERVER_URL` + `/app/finances/\|/app/budgets/\|/app/fitness/\|/app/` + `?checkout=success` conforme o plano. |
| `PAYMENTS_CHECKOUT_CANCEL_URL` | `payments.checkout-cancel-url` | URL de cancelamento do Checkout (opcional). Vazia = mesma lógica com `?checkout=cancel`. |
| `PAYMENTS_PORTAL_RETURN_URL` | `payments.portal-return-url` | URL de retorno do Billing Portal (opcional). Vazia = `SERVER_URL/app/`. |
| `USERS_SERVICE_URL` | `payments.users-service-url` | Base do `users` para `GET /internal/profiles` (padrão `http://localhost:8181`; no compose `http://users:8181`). |
| `INTERNAL_TOKEN` | `payments.internal-token` | Segredo compartilhado das rotas internas, do callback ao `budgets` e da consulta ao `users`. |
| `BUDGETS_SERVICE_URL` | `payments.budgets-service-url` | Base do `budgets` (padrão `http://localhost:8383`). |
| `STUDY_SERVICE_URL` | `payments.study-service-url` | Base do `study` para o callback de confirmação de crédito (padrão `http://localhost:9191`; no compose `http://study:9191`). |
| `STUDY_CREDIT_PRICE_CENTS` | `payments.study-credit-amount-cents` | Valor do crédito avulso de Estudos em centavos BRL (padrão `500`; deve ser igual ao configurado no `study`). |
| `PAYMENTS_LINK_TTL_DAYS` | `payments.link-ttl-days` | Validade em dias dos links `ACTIVE` antes do job marcá-los como `EXPIRED` (padrão 7; `<= 0` desliga). |
| `PAYMENTS_EXPIRATION_CHECK_INTERVAL_MS` | `payments.expiration-check-interval-ms` | Intervalo do job de expiração em milissegundos (padrão `300000` = 5 min). |
| `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` | — | Conexão PostgreSQL (compose). |

## Segurança

- Nenhum dado de cartão é recebido, armazenado ou trafegado; checkout, onboarding e portal são hospedados pelo Stripe. Apenas ids opacos do Stripe (incluindo `stripe_account_id`), plano, ciclo, status, datas e metadados ficam no banco; nenhum dado bancário do prestador é armazenado.
- Segredos, tokens, URLs de checkout/portal/onboarding/dashboard e valores/ids de cobrança não são registrados em log nem expostos em OpenAPI/erros. Respostas de erro são genéricas (`502`/`503`); mensagens de 409 do Connect orientam o usuário a configurar recebimentos.
- Rotas de usuário derivam o usuário exclusivamente de `X-User-ID` (injetado pelo gateway a partir do JWT); nunca aceitam `userId` do corpo/query. Usuário só enxerga a própria conta Connect/assinatura/portal/entitlements.
- Rotas `ADMIN` exigem `X-User-Roles` contendo `ADMIN` (gateway bloqueia `/payments/admin/**` para não-ADMIN com **403** e o serviço revalida com **403**); rotas `/internal/**` não são expostas pelo gateway (404) e exigem `X-Internal-Token`. No gateway, os únicos caminhos públicos do `payments` são os webhooks do Stripe (`/payments/webhooks/stripe` e `/payments/webhooks/stripe/connect`).
- Os webhooks rejeitam payload sem assinatura válida (400), são idempotentes por `event_id` e usam segredos separados (plataforma x Connect); eventos de link/checkout com conta conectada só são aceitos quando o `account` do evento coincide com o do link; eventos de destination charge da plataforma chegam sem `account` e são aceitos, e `account.*` só atualiza a conta conectada correspondente. Para assinaturas o estado local nunca confia no payload, sempre re-busca o estado canônico no Stripe.
- LGPD: a função `lgpd_purge_user` do banco `payments` apaga `payment_links`, `subscriptions`, `stripe_customers` `connected_accounts` e `study_credit_purchases` do titular por `user_id` (metadados do cliente incluídos) e é instalada no boot; `payment_webhook_events` não tem dados pessoais (só ids de eventos). A função SQL **não** chama o Stripe: o Stripe Customer/assinaturas/faturas e a conta Express permanecem na conta Stripe após a purga local (limitação operacional — ver abaixo).

## Limitações conhecidas

- Os apps de produto consomem os entitlements (Finanças, Fitness e Orçamentos aplicam seus gates/features); `STUDY` não está no catálogo nem nos entitlements.
- Links de pagamento avulsos: exigem conta Connect Express pronta (`chargesEnabled=true`); sem onboarding concluído o endpoint retorna 409 e o prestador precisa concluir o cadastro em Configurações > Pagamentos. A expiração é por tempo desde a criação (`PAYMENTS_LINK_TTL_DAYS`); não há cancelamento manual pelo usuário nem reativação do mesmo link no Stripe (ao gerar um novo, os anteriores `CANCELED`/`EXPIRED` são desativados em best-effort). Eventos `payment_intent.payment_failed` não são tratados para links (o `async_payment_failed` cobre a falha assíncrona do checkout).
- Stripe Connect: a taxa embutida é uma **estimativa de cartão** (padrão 3,99% + R$ 0,39) calculada no servidor e cobrada do cliente como item separado; o link aceita cartão e Pix, então pagamentos via Pix também saem com o acréscimo (a taxa Stripe é debitada da conta da plataforma, que retém a parcela do fee embutido para cobri-la; se a taxa real exceder o fee, a diferença fica com a plataforma, e o valor base é repassado integralmente à conta conectada via `transfer_data`). Ajuste `PAYMENTS_CONNECT_FEE_*` conforme o custo real. O recebimento é destination charge para a conta Express do prestador. Contas Express exigem que a plataforma tenha Connect habilitado e que o webhook Connect esteja configurado no painel.
- Assinaturas: sem portal/checkout configurados no dashboard do Stripe (produtos/preços/portal) o fluxo responde 503/502; o serviço não provisiona Price IDs (vêm de env). O portal responde 404 enquanto o usuário não tiver Stripe Customer criado por um checkout.
- Sem cache de entitlements: cada consulta lê assinaturas/planos e, na rota interna, consulta `users` em best-effort (timeout curto).
- `lgpd_purge_user` purga apenas o banco local (`subscriptions`/`stripe_customers`/`connected_accounts`); a exclusão do Stripe Customer, assinaturas/faturas e conta Express no Stripe precisa ser feita fora do fluxo SQL (painel/API do Stripe ou rotina operacional futura). Eventos de webhook já processados permanecem em `payment_webhook_events` sem dados pessoais.
- A listagem ADMIN carrega as assinaturas filtradas por plano/ciclo/usuário e aplica o filtro de status efetivo em memória antes de paginar (adequado ao volume atual; pode migrar para consulta SQL quando crescer).
- Créditos de estudo: o preço é fixo por env e deve coincidir entre `study` e `payments`; a compra `PENDING` é reaproveitada mesmo que o `returnUrl` mude; não há estorno/cancelamento manual pelo usuário (links expiram pelo job ou pelo Stripe). A compra só aparece em `study_credit_purchases` (não há listagem administrativa de compras nesta fase).
- Em produção é necessário cadastrar no painel do Stripe **dois** webhooks públicos: `https://<domínio>/payments/webhooks/stripe` (eventos de assinatura/fatura e links da plataforma) e `https://<domínio>/payments/webhooks/stripe/connect` (eventos de contas conectadas; checkouts de links legados direct charge, se houver), cada um com seu signing secret (`STRIPE_WEBHOOK_SECRET` e `STRIPE_CONNECT_WEBHOOK_SECRET`), além das chaves live/connect habilitadas.

## Build e testes

```bash
mvn -pl payments -am test
```

Testes não chamam o Stripe real: usam gateway mockado, servidor HTTP local para o SDK/clientes internos e H2 para persistência. Há testes de integração com o contexto completo (webhook → idempotência → entitlements → admin/cancelamento) e com Stripe sem chaves (serviço sobe; checkout/portal/webhook 503).
