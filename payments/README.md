# Payments

Serviço de pagamentos por **link do Stripe** para os orçamentos. O **budgets orquestra** o fluxo: o frontend fala apenas com o `budgets`, que chama o endpoint interno do `payments` para gerar o link; o Stripe entrega os eventos no webhook público do `payments`, que atualiza o link e notifica o `budgets` por callback interno.

## Estado atual

- Porta `8282`; banco `payments` (PostgreSQL, Flyway `V1__init.sql` + `V2__payment_links.sql`, `ddl-auto=validate`); registrado no Eureka.
- Não armazena dados de cartão nem payload completo do Stripe: apenas metadados do link (`budget_id`, `user_id`, `approval_token`, nome/e-mail do cliente, id/URL do link Stripe, valor em centavos, moeda, status, `paid_at`) e ids dos eventos processados para idempotência (`payment_webhook_events`).
- `GET /` → texto `"Payment service on"` (via gateway: `GET /payments/`); `GET /actuator/health` expõe `health,info,metrics,loggers,logfile`.
- Sem `STRIPE_SECRET_KEY`/`STRIPE_WEBHOOK_SECRET` o serviço sobe e health/ping funcionam; geração de link e webhook respondem **503**.

## Arquitetura do fluxo

```
frontend -> budgets POST /budgets/{id}/payment-link
budgets -> payments POST /internal/payment-links (X-Internal-Token)
payments -> Stripe API (Payment Link BRL, item inline, quantidade 1)
Stripe -> payments POST /payments/webhooks/stripe (público no gateway, só este caminho)
payments -> budgets POST /internal/budgets/payment-status (X-Internal-Token)
```

## Endpoints

Rotas internas (`/internal/**`) não são expostas pelo gateway (404). Todas exigem `X-Internal-Token` igual a `INTERNAL_TOKEN` (comparação em tempo constante; token ausente/errado/blank → **403**).

- `POST /internal/payment-links` — cria/reaproveita link de pagamento para um orçamento.
  Corpo: `{ "budgetId": uuid, "userId": uuid, "approvalToken": uuid?, "clientName": string?, "clientEmail": string?, "amountCents": >0, "currency": "BRL", "description": string?, "returnUrl": url? }`.
  - Moeda normalizada em maiúsculas; apenas `BRL` é aceito; campos têm limites de tamanho e `returnUrl` exige `http/https`.
  - Idempotente por orçamento/usuário: se existe link `ACTIVE`, devolve o mesmo link sem chamar o Stripe; se existe `PAID`, responde **409**; links anteriores `CANCELED`/`EXPIRED` são desativados no Stripe em best-effort e um novo `ACTIVE` é criado.
  - Resposta (`200`): `{ "id", "budgetId", "stripePaymentLinkId", "url", "amountCents", "currency", "status", "paidAt", "createdAt" }`.
  - Falha de configuração do Stripe → **503**; erro/indisponibilidade do Stripe → **502** (mensagem genérica, sem detalhes internos).
- `GET /internal/payment-links?budgetId=&userId=` — devolve o link mais recente do orçamento/usuário (com status atual) ou **404** se não houver.
- `POST /webhooks/stripe` — webhook público (externo via gateway: `POST /payments/webhooks/stripe`). Recebe o corpo cru e o header `Stripe-Signature`.
  - Assinatura inválida/ausente → **400**; segredo não configurado → **503**; evento processado → **200** (`{"received":true}`).
  - `checkout.session.completed` só marca o link como `PAID` quando `payment_status=paid`; `checkout.session.async_payment_succeeded` também marca `PAID`. `checkout.session.expired` marca o link `ACTIVE` como `EXPIRED` e `checkout.session.async_payment_failed` marca como `CANCELED`. Confere valor (`amount_total`) e moeda quando presentes no evento de `PAID`; divergência não marca `PAID`.
  - Link desconhecido ou tipo de evento não tratado é registrado como processado e responde **200**; eventos `EXPIRED`/`CANCELED` para links que não estão mais `ACTIVE` são ignorados (o status não é rebaixado).
  - Evento reproduzido (`event_id` já em `payment_webhook_events`) → **200 sem efeito**.
  - Ao marcar `PAID`, `EXPIRED` ou `CANCELED`, chama o `budgets` (`POST /internal/budgets/payment-status`) com `{budgetId, paymentLinkId, paymentStatus, paidAt}` (`paidAt` só em `PAID`). Se o callback falhar, o evento **não** é gravado como processado e a resposta é **500** para o Stripe reenviar; o retry reenvia o callback e só então grava o evento. Em `EXPIRED`/`CANCELED` o link do Stripe também é desativado em best-effort.
  - Timeouts curtos (~5 s) nas chamadas ao Stripe/budgets.
- Job agendado de expiração (`@Scheduled`): procura links `ACTIVE` criados há mais que `PAYMENTS_LINK_TTL_DAYS` (padrão 7 dias; `<= 0` desliga) a cada `PAYMENTS_EXPIRATION_CHECK_INTERVAL_MS` (padrão 300000 = 5 min), notifica o `budgets` com `EXPIRED`, marca o link como `EXPIRED` e desativa o link no Stripe em best-effort. Se o callback falhar, o link permanece `ACTIVE` para nova tentativa no próximo ciclo; um link que falhar não impede os demais.

## Configuração

| Variável | Propriedade | Descrição |
| --- | --- | --- |
| `STRIPE_SECRET_KEY` | `stripe.secret-key` | Chave secreta do Stripe. Vazia = geração de link indisponível (503). |
| `STRIPE_WEBHOOK_SECRET` | `stripe.webhook-secret` | Segredo do endpoint de webhook (assinatura `Stripe-Signature`). Vazio = webhook 503. |
| `STRIPE_API_BASE` | `stripe.api-base` | Opcional; sobrescreve a base da API Stripe (testes/mock). Vazio = padrão do SDK. |
| `INTERNAL_TOKEN` | `payments.internal-token` | Segredo compartilhado das rotas internas e do callback ao `budgets`. |
| `BUDGETS_SERVICE_URL` | `payments.budgets-service-url` | Base do `budgets` (padrão `http://localhost:8383`). |
| `PAYMENTS_LINK_TTL_DAYS` | `payments.link-ttl-days` | Validade em dias dos links `ACTIVE` antes do job marcá-los como `EXPIRED` (padrão 7; `<= 0` desliga). |
| `PAYMENTS_EXPIRATION_CHECK_INTERVAL_MS` | `payments.expiration-check-interval-ms` | Intervalo do job de expiração em milissegundos (padrão `300000` = 5 min). |
| `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` | — | Conexão PostgreSQL (compose). |

## Segurança

- Nenhum dado de cartão é recebido, armazenado ou trafegado; o checkout é hospedado pelo Stripe. Apenas status/URL/valor/metadados ficam no banco.
- Segredos, tokens, URLs de pagamento e valores não são registrados em log nem expostos em OpenAPI/erros.
- O webhook é o único caminho público do serviço no gateway (quando roteado para `payments`); o gateway remove headers de identidade forjados e continua bloqueando `/internal/**`.
- O webhook rejeita payload sem assinatura válida e é idempotente por `event_id`.
- LGPD: a função `lgpd_purge_user` do banco `payments` apaga `payment_links` do titular por `user_id` (metadados do cliente incluídos) e é instalada no boot; `payment_webhook_events` não tem dados pessoais.

## Limitações conhecidas

- A expiração é por tempo desde a criação do link (`PAYMENTS_LINK_TTL_DAYS`); não há cancelamento manual pelo usuário nem reativação do mesmo link no Stripe (ao gerar um novo, os anteriores `CANCELED`/`EXPIRED` são desativados em best-effort).
- Não há cobrança recorrente, assinaturas, estorno ou conciliação de repasses; o escopo é link de pagamento avulso em BRL. Eventos `payment_intent.payment_failed` não são tratados (o `async_payment_failed` já cobre a falha assíncrona do checkout).
- Em produção é necessário cadastrar a URL pública `https://<domínio>/payments/webhooks/stripe` no painel do Stripe e configurar as chaves live/segredo do webhook.

## Build e testes

```bash
mvn -pl payments -am test
```

Testes não chamam o Stripe real: usam gateway mockado, servidor HTTP local para o SDK/cliente interno e H2 para persistência.
