# Regras de negócio — plataforma EHS (microservices)

> Vale para todos os serviços. Regras específicas de cada produto (API, compartilhamento,
> importação etc.) ficam no README do respectivo serviço; o índice está no `README.md`.

## 1. Contas e autenticação

- Toda conta de login pertence a **um** usuário (`users`). Compartilhamento de dados
  entre usuários existe apenas no `finances` (conta financeira compartilhada por
  convite — dono e membros `ACTIVE`); as regras detalhadas estão em
  [`finances/README.md`](finances/README.md).
- Uma conta tem status (`UserStatus`): `OK`, `WAITING_CONFIRMATION`, `DELETED`, `BLOCKED`.
  - O cadastro sempre cria `WAITING_CONFIRMATION`; a conta só entra depois da confirmação.
  - `WAITING_CONFIRMATION → OK` pela confirmação; `OK ⇄ BLOCKED` só por ADMIN;
    `→ DELETED` só por exclusão administrativa (soft delete) e não há retorno.
  - Bloquear incrementa `tokenVersion`. No próprio `users`, a validação de status/`ver`
    invalida imediatamente seus endpoints (inclusive `/auth/me`); o gateway valida
    status/`tokenVersion` no `users` com cache curto (`API_SECURITY_SESSION_CACHE_TTL_SECONDS`,
    padrão 30 s) para as demais rotas, então a revogação vale em até esse intervalo
    (com `users` indisponível o gateway responde 503 — falha fechada).
- O login exige o campo `app` (`ADMIN`, `BUDGETS`, `FINANCES`, `STUDY`, `FITNESS`) e
  aceita `role`. Quando o app tem mais de uma role e o cliente não informa, vale a role
  de auto-cadastro (`AppScope.signupRoles()`; `FITNESS` → `HEALTH_USER`). Se a conta
  ainda não tem a role do app, o login envia o link de vínculo e responde **202 sem
  token**; **403** fica para conta inativa, app `ADMIN` e role fora do app. Erros:
  - **401** = não autenticado (token ausente/inválido, sessão expirada) → os fronts
    limpam a sessão e voltam ao login.
  - **403** = autenticado sem permissão (app/role/ADMIN) → os fronts apenas avisam
    "sem permissão", **sem** deslogar.
- Senhas são BCrypt; reset por e-mail é token de uso único (30 min) e qualquer mudança
  de `tokenVersion` invalida os tokens pendentes.
- Validade da sessão: o JWT vale `API_SECURITY_TOKEN_TTL_HOURS` (padrão 168 h = 7 dias)
  e **`GET /auth/me` devolve um token renovado** (expiração deslizante). Os clientes
  devem persistir o token devolvido por `/auth/me`, de modo que quem usa o app com
  frequência não precise entrar de novo; inatividade maior que a validade força novo
  login (401). O cookie dos sites (Finanças e Orçamentos) é persistente (30 dias) —
  a validade real continua sendo a do JWT.
- Troca de senha autenticada (`PUT /auth/password`): exige a senha atual correta, nova
  senha com ao menos 8 caracteres e diferente da atual. Senha atual errada retorna 400
  (não 401) para os fronts não derrubarem a sessão. A troca persiste só o hash e
  incrementa `tokenVersion`, encerrando as demais sessões; a sessão que fez a troca
  recebe um token novo na resposta (mesmo `aud` do token usado na chamada).
- Cadastro (`POST /auth/register`) exige **CPF** para qualquer role: normalizado para 11
  dígitos e validado pelos dígitos verificadores; inválido → **400** `CPF inválido: informe 11 dígitos válidos`;
  repetido entre contas não `DELETED` → **409** `CPF já cadastrado`. O CPF é único por
  conta (índice único parcial `WHERE cpf IS NOT NULL AND status <> 'DELETED'`); contas
  legadas/admin sem CPF continuam válidas para login. O CPF é exposto apenas no próprio
  perfil (`/auth/me`, login) e em respostas ADMIN (`UserResponseDTO`/export), nunca em
  rotas públicas ou perfis internos.
- Login com Google exige `email_verified = true` e **somente contas já vinculadas**: o
  vínculo é pelo `sub` do ID token (`google_sub`), não pelo e-mail; não há provisionamento
  automático para e-mail desconhecido nem criação de conta no primeiro login. `sub` não
  vinculado → **401** `Conta Google não vinculada. Entre com e-mail e senha e vincule o Google no seu perfil.`.
  O `sub` pertence a no máximo uma conta e cada conta tem no máximo um Google vinculado;
  o e-mail do Google não precisa ser igual ao e-mail da conta. Contas `BLOCKED`/`DELETED`
  não logam nem são recriadas.
- Vínculo com Google: `POST /auth/google/link` (autenticado, campo `tokenGmail`) exige
  token válido e `sub` livre; reenviar o mesmo `sub` é idempotente; usuário já vinculado a
  outro Google → **409** `Já existe uma conta Google vinculada. Desvincule antes de vincular outra.`;
  `sub` de outra conta → **409** `Conta Google já vinculada a outro usuário`. O cadastro
  aceita `tokenGmail` opcional e faz o vínculo na criação com as mesmas validações/conflitos.
  `DELETE /auth/google/unlink` é idempotente quando não há vínculo, mas é bloqueado (**409**
  `Defina uma senha antes de desvincular o Google: a conta ficaria sem método de acesso`)
  para contas sem senha local. `/auth/me` e o login expõem `googleLinked`/`googleEmail`
  do próprio usuário.
- `tokenVersion` (`ver` no JWT) é incrementado ao trocar senha, alterar roles,
  bloquear, confirmar acesso a app e "sair de todas as sessões".
- O `ver`/status é validado pelo `users` nos próprios endpoints e pelo gateway (via
  `GET /internal/sessions/{id}`, com cache curto e falha fechada) nas demais rotas;
  bloqueio, troca de senha, mudança de roles ou logout-all invalidam os tokens em até
  `API_SECURITY_SESSION_CACHE_TTL_SECONDS` (padrão 30 s), sem esperar a expiração do JWT
  (padrão 168 h). Tokens com `ver` mais novo que o cache forçam nova consulta.
- Segurança dos dados: o e-mail é normalizado (trim + lowercase) e único; senhas nunca
  aparecem em DTOs/logs.

## 2. Roles e escopo de aplicação

| App (`AppScope`) | Roles aceitas |
| --- | --- |
| `ADMIN` | `ADMIN` |
| `BUDGETS` | `BUDGETS` |
| `FINANCES` | `FINANCES` |
| `STUDY` | `STUDY` |
| `FITNESS` | `HEALTH_USER`, `HEALTH_PERSONAL`, `HEALTH_NUTRITIONIST` |

- `ADMIN` passa em todos os apps (acesso administrativo).
- Role `ADMIN` só existe via seed; não pode ser concedida nem removida pela API.
- Roles de ADMIN são geridas apenas por ADMIN; o próprio usuário não altera as suas.
- O gateway valida token e, para os serviços com `AppScope` (`budgets`, `finances`,
  `study`, `fitness`), exige `aud` (app) + role da rota; injeta `X-User-ID` e
  `X-User-Roles` (CSV). O serviço de destino confia nesses headers.
- O `payments` não tem `AppScope` próprio: o gateway valida o JWT, injeta
  `X-User-ID`/`X-User-Roles` e bloqueia `/payments/admin/**` (e `/payments/admin`) com
  **403** para quem não tem a role `ADMIN`; o próprio `payments` revalida `X-User-ID`
  (401) e `ADMIN` (403) como segunda camada. O webhook `POST /payments/webhooks/stripe`
  é público; `/payments/internal/**` responde 404 no gateway.
- O serviço `tasks` é compartilhado por `STUDY` e `BUDGETS` (lembretes): o gateway aceita
  token cujo `aud` seja um dos dois, injeta `X-App-Scope` com a aplicação do token e o
  service devolve (e altera) somente tarefas com o `source` correspondente. Origem no
  token de outra aplicação → 403; tarefa de outra origem → 404.
- Rotas `/internal/**` são bloqueadas no gateway com 404, mesmo com token válido. As
  consultas internas `fitness -> users` (`/internal/profiles*`), `assistant -> finances`
  (`/internal/assistant/**`), `budgets -> payments` (`/internal/payment-links`),
  `payments -> budgets` (`/internal/budgets/payment-status`), `apps -> payments`
  (`/internal/entitlements`), `study -> payments` (`/internal/study/credit-purchases`),
  `payments -> study` (`/internal/study/credits/confirm`) e `payments -> users` (`/internal/profiles?ids=`) usam o
  segredo compartilhado `X-Internal-Token` (comparação em tempo constante;
  ausente/errado/blank → 403, falha fechada) e nunca são expostas ao cliente; o
  `finances` também consulta `/internal/profiles` do `users` para vincular convites a
  contas existentes.
- No `fitness`, o gateway garante apenas `aud` + role `HEALTH_*`; o serviço valida o
  vínculo aluno ↔ profissional, o domínio (treinos vs dieta) e o modo somente leitura do
  aluno.
- Exceção intencional: as rotas do serviço `users` **não** são restritas por role no
  gateway, porque ele é compartilhado por todos os produtos (auto-perfil e vínculo de
  acesso). A proteção administrativa fica no próprio serviço
  (`@OnlyAdmin`/`@PreAuthorize`), que devolve 403 para role não-ADMIN.

## 3. Acesso a várias aplicações

- Quem já tem conta e entra em outro app informa `app` (+ `role` quando necessário) no
  **login**: se a role ainda não existe, recebe o link de **vínculo de acesso**
  (`APP_ACCESS`) que adiciona a role **sem alterar a senha** e o login responde 202 sem
  token. Sem `role` informada, o vínculo usa a role de auto-cadastro do app
  (`FITNESS` → `HEALTH_USER`). O cadastro (`/auth/register`) de e-mail existente não
  cria conta nem envia e-mail; a resposta genérica orienta a fazer login.
- Contas `BLOCKED`/`DELETED` não recebem e-mail e não geram novo cadastro.
- A confirmação do vínculo não passa por ADMIN (é feita pelo dono do e-mail).
- As páginas `/user/confirm/{id}` e `/user/app-access` são estáticas (mesmo padrão do
  reset) e chamam a API; `GET /users/confirm/{id}` é público no gateway e não devolve
  dados do usuário.
- Vínculo de conta Google é no nível da **conta** (não do app): `POST /auth/google/link`
  e `DELETE /auth/google/unlink` exigem JWT, atuam sempre no usuário autenticado e não
  adicionam roles nem alteram senha. Depois de vinculado, o login com `tokenGmail` para
  qualquer app usa o mesmo fluxo de role/vínculo de acesso descrito acima.

## 4. Empresas

- Cada usuário pode ter **uma** empresa; ela é criada no cadastro apenas para
  `BUDGETS`, `HEALTH_PERSONAL` e `HEALTH_NUTRITIONIST` (nome derivado do usuário).
- A empresa pode ser renomeada pelo dono (`PUT /companies/{id}`).
- Excluir a empresa exclui (soft delete) todos os usuários dela.
- Listagem/consulta/exportação de empresas é **ADMIN-only** (`@OnlyAdmin` no service,
  rota sem acesso para usuário comum; validado: 403 para role não-ADMIN).

## 4.1 Funcionários / ajudantes / terceiros (Users)

- Recurso `workers` do serviço `users` (externo `/users/workers`): CRUD autenticado com listagem paginada por `name`/`type`, `POST`, `GET`/`PUT`/`DELETE` por id. O dono é sempre o usuário autenticado (principal), garantindo isolamento por `user_id`.
- Campos obrigatórios no cadastro e na edição: `name`, `email` (válido), `phone`, `cpf` e `type` (`WorkerType`: `FUNCIONARIO`, `AJUDANTE`, `TERCEIRO`). Por ora só identificação e tipo; sem valor/hora ou regra de pagamento/repasse.
- CPF: normalizado (somente 11 dígitos) e validado pelos dígitos verificadores; inválido, repetido ou com tamanho diferente de 11 → 400. Único por usuário entre registros não excluídos (→ 409 "CPF já cadastrado"), garantido no service (na edição exclui o próprio registro) e por índice único parcial `(user_id, cpf) WHERE status <> 'DELETED'` (`V2__workers.sql`).
- Status interno `ACTIVE`/`DELETED` não trafega no payload; exclusão apenas por `DELETE` (soft delete via `@SQLDelete`/`@SQLRestriction`). Registro inexistente ou de outro usuário em leitura/edição → 404; `DELETE` de registro de outro usuário é no-op. Isolamento por `user_id` nas queries (`findByIdAndUserId` e listagens por usuário), sem tenant filter no `users`.
- LGPD: dados entram na purga do titular (`lgpd_purge_user` cobre `workers` e faz hard delete por `user_id` antes de remover o usuário).

## 5. Isolamento de dados (multi-tenant)

- Cada linha de domínio pertence a um dono (`user_id`; no `fitness`, `student_id`);
  nenhum usuário vê dado de outro.
- No serviço `budgets` o isolamento é feito por filtro Hibernate (`userFilter`) + queries
  `findByIdAndUserId`; no `finances` as entidades têm `owner_id`/`user_id` nas queries e
  as contas podem ser compartilhadas por convite: o dono e os membros `ACTIVE` acessam os
  dados da conta, categorias visíveis incluem os usuários das contas compartilhadas ativas
  (edição/exclusão de categoria é do dono dela) e gestão da conta (editar, convidar/revogar)
  é exclusiva do dono — detalhes em [`finances/README.md`](finances/README.md);
  em `study`/`tasks` as queries são sempre por usuário do token (no `tasks`, também pela
  aplicação de origem).
- No `fitness`, o plano (treino, agenda, plano de periodização e refeição) pertence ao
  **aluno** (`student_id`). O usuário do token é o próprio aluno ou um profissional com
  vínculo ativo; consultas usam o aluno-alvo validado, nunca um id arbitrário do payload.
  Escrita exige role do domínio + vínculo; aluno com profissional ativo no domínio é
  somente leitura. Config e acompanhamento diário são privados do aluno.
- `@Filter` **não** vale para `findById`: leituras por id sempre usam variante por usuário.
- Bulk updates precisam repetir o filtro do dono (`AND user_id = :userId`; no `fitness`,
  `AND student_id = :studentId`).
- Requisição sem `X-User-ID` em rota privada = 401 (falha fechada).
- O `budgets` usa Spring Security stateless: as rotas privadas exigem o `X-User-ID`
  injetado pelo gateway (saúde, Swagger e docs são públicas). Exceção: `/budgets/public/**`
  no serviço — caminho externo `/budgets/budgets/public/**` no gateway — (leitura e decisão
  do orçamento) é autenticada pelo token da URL, não pelo usuário: não aplica o filtro de
  tenant e o gateway libera o caminho sem JWT. O link expira em `approvalTokenExpiresAt`
  (`validate` dias a partir da geração/regeneração; fallback `BUDGETS_PUBLIC_LINK_TTL_DAYS`,
  padrão 30); link expirado → **410**. O dono pode rotacionar o token pelo endpoint privado
  `POST /budgets/{id}/approval-token/regenerate`, invalidando o link anterior. As rotas
  públicas têm rate limit por IP (`BUDGETS_PUBLIC_RATE_LIMIT_PER_MINUTE`, padrão 60/min;
  excedente → **429**). O callback `/internal/budgets/payment-status`
  dispensa `X-User-ID` mas exige `X-Internal-Token` (o gateway bloqueia `/internal/**`). Os demais serviços de produto aplicam o
  mesmo requisito por filtro próprio. Em todos, a porta do serviço não pode ser publicada
  no host (só via gateway).

## 5.1 Pagamentos (Orçamentos)

- **Budgets orquestra**: o frontend só fala com o `budgets`. `POST /budgets/{id}/payment-link` (privado, dono do orçamento; outro usuário/inexistente → 404) gera/reaproveita o link de pagamento no `payments`; o `payments` cria o Payment Link no Stripe e expõe apenas rotas internas + o webhook público `POST /payments/webhooks/stripe` (no gateway, somente esse caminho do serviço `payments` é público).
- Elegibilidade: apenas orçamentos `APPROVED` ou `WORKING` (demais → 409), total > 0 em BRL (zero/negativo/nulo → 400) e ainda não `PAID` (→ 409). Com `paymentStatus=PENDING` e `paymentUrl` presente, a chamada é idempotente e devolve o link atual; no `payments`, link `ACTIVE` do orçamento é reaproveitado e `PAID` → 409.
- Status de pagamento (`PaymentStatus`): `NONE` (padrão), `PENDING`, `PAID`, `CANCELED`, `EXPIRED`; expostos no DTO privado e público (`paymentUrl`, `paymentStatus`, `paymentLinkId`, `paidAt`). O status do orçamento no kanban não é alterado pelo pagamento. A listagem de orçamentos aceita o filtro opcional `?paymentStatus=` (valor inválido → 400).
- O webhook do Stripe valida `Stripe-Signature` (400 inválida, 503 sem segredo configurado), é idempotente por `event_id` e marca `PAID` em `checkout.session.completed` pago ou `async_payment_succeeded` (conferindo valor/moeda quando presentes), `EXPIRED` em `checkout.session.expired` e `CANCELED` em `checkout.session.async_payment_failed` — eventos `EXPIRED`/`CANCELED` só alteram links `ACTIVE` (sem rebaixar `PAID`). Só depois de notificar o `budgets` com sucesso o evento é gravado como processado; falha no callback devolve 500 para o Stripe reenviar.
- Um job agendado no `payments` marca links `ACTIVE` com mais de `PAYMENTS_LINK_TTL_DAYS` (padrão 7 dias; `<= 0` desliga) como `EXPIRED`, notifica o `budgets` e desativa o link no Stripe em best-effort; o ciclo roda a cada `PAYMENTS_EXPIRATION_CHECK_INTERVAL_MS` (padrão 5 min) e tenta de novo no próximo ciclo se o callback falhar.
- O callback interno ao `budgets` (`POST /internal/budgets/payment-status`, `X-Internal-Token`) ignora link obsoleto (200), trata `PAID` como terminal (sem downgrade, idempotente) e não altera `BudgetStatus`, URL ou valor.
- Segurança/LGPD: nenhum dado de cartão é armazenado ou trafegado (checkout hospedado pelo Stripe); apenas metadados/status/URL/valor e ids de eventos ficam no banco. Segredos, tokens, URLs de pagamento e valores nunca entram em log, OpenAPI ou mensagens de erro; falhas de integração respondem 502/503 genéricos. Sem `STRIPE_SECRET_KEY`/`STRIPE_WEBHOOK_SECRET` o `payments` sobe normalmente, mas geração de link/webhook respondem 503.

## 5.2 Assinaturas e entitlements

- **Catálogo** (seed `V3__subscriptions.sql`/`PlanCatalogSeeder`; preços em BRL):
  - `FINANCES` (Finanças): R$ 20,00/mês, R$ 57,00/trimestre, R$ 216,00/ano; concede `FINANCES`.
  - `BUDGETS` (Orçamentos): R$ 30,00/mês, R$ 85,50/trimestre, R$ 324,00/ano; concede `FINANCES` + `BUDGETS` (combo).
  - `ALL` (Tudo): R$ 60,00/mês, R$ 171,00/trimestre, R$ 648,00/ano; concede `FINANCES` + `BUDGETS` + `FITNESS` (`STUDY` fica fora nesta fase).
  - Ciclos `MONTHLY`/`QUARTERLY`/`YEARLY`; trial padrão de 3 dias (`PAYMENTS_TRIAL_DAYS`). Os Price IDs do Stripe por plano/ciclo vêm de env (`STRIPE_PRICE_*`), nunca do banco; ausente → checkout **503**.
- **Checkout/Portal**: apenas o usuário autenticado (`X-User-ID`, nunca `userId` do corpo/query) compra para si. O `payments` mantém um Stripe Customer por usuário (`stripe_customers`); o checkout é `mode=subscription` com metadata `userId`/`planCode`/`cycle` e `client_reference_id`. Usuário com assinatura elegível → 409; com checkout `PENDING` não expirado → 409 (expirado é cancelado e substituído). Portal sem Customer → 404. Sem chaves Stripe ou Price ID → 503.
- **Status**: `PENDING` (checkout iniciado / `incomplete`), `TRIALING`, `ACTIVE`, `CANCELED` e `GRACE` (carência após `invoice.payment_failed`/`past_due` por `PAYMENTS_GRACE_DAYS`, padrão 1 dia; a carência nunca é estendida por eventos repetidos; expirada vira `CANCELED`). `cancel_at_period_end=true` mantém o acesso até `currentPeriodEnd`; depois disso o status efetivo é `CANCELED`.
- **Webhook** (`POST /payments/webhooks/stripe`, público, idempotente por `event_id`): eventos de assinatura/fatura (`checkout.session.completed` com assinatura, `checkout.session.expired` de checkout de assinatura, `customer.subscription.*`, `invoice.paid`, `invoice.payment_failed`) re-buscam sempre o estado canônico da assinatura no Stripe e derivam o status local; nunca confiam no payload. Eventos de link de pagamento de orçamento continuam no fluxo anterior (§5.1). O evento só é gravado como processado após o processamento local concluir.
- **Entitlements** (`GET /payments/internal/entitlements?userId=`, `X-Internal-Token`, gateway 404; também embutidos em `GET /payments/subscriptions/me`): `apps` traz sempre `FINANCES`, `BUDGETS` e `FITNESS` (`STUDY` não é exposto). Assinatura efetivamente elegível (`TRIALING`/`ACTIVE`/`GRACE` com `graceUntil` futuro e período não vencido quando `cancel_at_period_end`) libera os apps do plano em `plan=PAY`; sem assinatura elegível o app fica `FREE`; várias assinaturas elegíveis → união dos apps. `ADMIN` recebe sempre os 3 apps em `PAY` sem assinatura (via `X-User-Roles` em `/subscriptions/me` ou perfil do `users` na rota interna, consultado em best-effort). `limits` com `null` = ilimitado; formatos exatos em [`payments/README.md`](payments/README.md).
- **ADMIN** (`/payments/admin/subscriptions...`, role `ADMIN` obrigatória no gateway e no serviço): listagem paginada com filtros `status` (efetivo), `planCode`, `cycle`, `userId`; cancelamento imediato ou no fim do período (`atPeriodEnd`); reembolso da última cobrança paga; `resync` do estado canônico. Ações sem vínculo Stripe quando exigem Stripe → 409; já cancelada → 409; falha do Stripe → 502/503. O usuário comum nunca acessa essas rotas (403).
- **Segurança/LGPD**: sem dados de cartão no banco (checkout/portal hospedados no Stripe); nenhuma URL de checkout/portal, segredo, token ou id de cobrança vai para log/erro/OpenAPI; respostas de erro do gateway são genéricas (502/503). `lgpd_purge_user` apaga `subscriptions`, `stripe_customers` e `payment_links` do titular; a exclusão do Customer/assinaturas no Stripe não é feita pela função SQL (limitação operacional documentada).
- **Escopo**: fase 1 entrega catálogo, cobrança recorrente, webhooks, entitlements e ADMIN; os apps de produto ainda não aplicam bloqueios/limites (fase 2). `STUDY` fica fora do catálogo/entitlements e usa cotas + créditos avulsos (§5.3).

## 5.3 Estudos: cotas mensais free + créditos avulsos

- **Modelo**: `STUDY` não tem assinatura recorrente no catálogo. Cada usuário tem cota mensal gratuita de **1 revisão ABNT** (`abntReview`; compartilhada entre `POST /study/review/analyze` e `/analyze-url`) e **1 geração de simulado** (`simulation`; `POST /study/simulations/generate`). Excedente consome **1 crédito avulso de R$ 5,00** (`500` centavos BRL), compartilhado entre os dois recursos, sem expiração.
- **Contagem e fuso**: uso mensal persistido por `user_id` + recurso + mês `YYYY-MM` em `study_monthly_usage`; o mês vira em `America/Sao_Paulo` (`STUDY_CREDITS_TIME_ZONE`, configurável), zerando a cota gratuita sem apagar histórico. Limites gratuitos configuráveis (`STUDY_FREE_REVIEW_LIMIT`/`STUDY_FREE_SIMULATION_LIMIT`, padrão 1) e preço (`STUDY_CREDIT_PRICE_CENTS`, padrão 500; igual no `study` e no `payments`).
- **Créditos**: `study_credit_accounts` (saldo) + `study_credit_ledger` (`PURCHASE`/`CONSUME`, com `purchase_id` único para idempotência). O crédito só é debitado após a ação concluir com sucesso (reserva antes, devolução em falha; falha não incrementa cota nem debita crédito). Bloqueio por limite ocorre antes de chamar extração/ABNT/Groq. Concorrência tratada com lock pessimista e retry único em violação de unicidade (sem saldo negativo nem excesso de uso). **ADMIN** ignora limites/créditos e não consome cota nem crédito.
- **402**: sem cota e sem crédito, a ação é bloqueada com **402** `{"code":"PLAN_LIMIT_EXCEEDED","feature":"abntReview|simulation","limit":<n>,"current":<n|null>,"message":"..."}` (JSON cru, mesmo contrato de `finances`; a ação não executa).
- **Rotas do usuário** (gateway `/study/**`; `X-User-ID`, nunca `userId` do corpo/query):
  - `GET /study/credits` — resumo do mês corrente, fuso, flag `admin`, uso/limite por recurso (`abntReview`, `simulation`), saldo de créditos e preço em centavos (envelope `DefaultResponse`).
  - `POST /study/credits/purchase` — corpo opcional `{ "returnUrl": "http/https?" }`; chama o `payments` e devolve `{ paymentId, url, amountCents, currency, status }` (envelope `DefaultResponse`) para redirecionar ao checkout. `payments` indisponível/sem Stripe → **503**; falha do Stripe → **502**; nunca 402. URLs de pagamento não são logadas.
- **Rotas internas** (gateway 404, `X-Internal-Token` tempo constante):
  - `POST /payments/internal/study/credit-purchases` (`{ userId, returnUrl? }`) — o `payments` cria/reaproveita compra `PENDING` do usuário com link Stripe fixo de 500 BRL, persiste em `study_credit_purchases` e devolve `{ id, userId, stripePaymentLinkId, url, amountCents, currency, status, paidAt, createdAt }`.
  - `POST /study/internal/study/credits/confirm` (`{ purchaseId, userId, amountCents, currency, paidAt? }`) — confirma o crédito de forma **idempotente por `purchaseId`** (reenvio → `credited:false`), validando valor igual ao preço configurado e moeda `BRL` (divergência → 400; compra de outro usuário → 409); resposta `{ purchaseId, credited, creditsBalance }`.
- **Webhook**: o webhook público do `payments` também trata os eventos do link de crédito de estudo (`checkout.session.completed` pago/`async_payment_succeeded` → `PAID` + callback ao `study`; `expired` → `EXPIRED`; `async_payment_failed` → `CANCELED`, sem callback). Valor/moeda divergentes não creditam. Se o callback ao `study` falhar, o evento **não** é marcado como processado e o webhook responde **500** para o Stripe reenviar; o retry reconfirma de forma idempotente (um crédito por compra). O job de expiração do `payments` também expira compras `PENDING` antigas.
- **Segurança/LGPD**: `study` e `payments` não confiam em `userId` do corpo nas rotas de usuário; tokens, segredos e URLs de pagamento nunca entram em log/erro; o `payments` sobe sem Stripe (compra → 503). `lgpd_purge_user` do `study` apaga `study_monthly_usage`, `study_credit_accounts` e `study_credit_ledger`; a do `payments` apaga `study_credit_purchases`.

## 6. Exclusão de dados

- Exclusões de negócio são **soft delete** (`status = DELETED` + `@SQLRestriction`).
- Exclusão via `DELETE`; o `PUT` rejeita `DELETED` com 400 em todas as entidades com status.
- Registros excluídos continuam no banco para histórico/auditoria.
- **Exceção consciente**: a solicitação de exclusão de dados do titular (LGPD, só por
  e-mail) faz **hard delete** via `lgpd_purge_user` apenas nos fluxos de purga
  (`scripts/purge-user`); todo o resto continua soft delete.
- No `payments`, a purga cobre `payment_links`, `subscriptions`, `stripe_customers` e `study_credit_purchases`; no `study`, cobre também `study_monthly_usage`, `study_credit_accounts` e `study_credit_ledger`; a
  remoção do Stripe Customer/assinaturas/faturas na conta Stripe não é executada pela
  função SQL e precisa ser tratada operacionalmente (limitação conhecida).

## 7. Links e páginas centrais

- Domínio único servido pelo nginx: landing em `/` (`infra/platform`); `/app` e `/app/`
  redirecionam (301) para `/`; política de privacidade em `/app/privacidade/`; reset de
  senha em `/user/reset-password`; confirmação de cadastro em `/user/confirm/{uuid}`;
  vínculo de acesso em `/user/app-access`.
- E-mails transacionais usam `SERVER_URL` como base; em produção precisa ser o domínio
  público (HTTPS).
- A política de privacidade é única para todos os produtos e cobre LGPD/Loja.

## 7.1 Bancos de dados

- `init.sql` só cria os databases e **não roda** em volume existente; vale apenas para
  ambientes novos. Ambientes existentes são atualizados pelos scripts de `migrations/`
  (o rename `crm`/`orcamentos` → `budgets` já foi executado em produção e local).

## 8. Observabilidade e auditoria

- Auditoria de operações administrativas (create/update/delete/status/confirmação/
  reenvio/invalidação de sessão) é registrada em log, sem tabela própria.
- Dados sensíveis (senha, tokens, valores financeiros) não entram em log nem em OpenAPI.

## 9. Marca dos produtos

- Cada produto tem nome próprio curto, igual na web e no app: Estudos, Finanças,
  Fitness, Orçamentos, Compras e Admin. Identificadores internos (pacotes Android,
  `applicationId`, nomes de serviço e de repositório) **não** acompanham o nome.
- Todo cliente cita a marca-mãe: "Desenvolvido por EHS Solutions" no rodapé, sidebar
  ou drawer, e a landing `/` apresenta os produtos como apps da EHS Solutions.
- Cor de marca da plataforma: indigo `#4F46E5` (dark `#818CF8`); cada app usa o ícone
  próprio e não reaproveita o de outro produto.
