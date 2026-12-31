# Gateway

API gateway reativo (**Spring Cloud Gateway WebFlux**) e única porta de entrada das APIs na arquitetura Docker. Valida o JWT, aplica o escopo de aplicação/role, remove headers de identidade forjados e encaminha a requisição ao serviço descoberto no Eureka.

## Configuração

- Porta: `8080` (`spring.application.name=gateway`).
- `spring.cloud.gateway.server.webflux.discovery.locator.enabled=true` (service id em minúsculas): cada serviço registrado (`users`, `budgets`, `shops`, `finances`, `assistant`, `tasks`, `study`, `fitness`, `notifications`, `payments`) vira rota `/<servico>/**`; o prefixo é removido antes de chegar ao serviço.
- Rotas explícitas:
  - `/health`, `/health/**` → `lb://fitness`, `RewritePath` remove `/health` (alias para as rotas do `fitness`).
  - `/admin`, `/admin/**` → `lb://admin`, `RewritePath` remove `/admin` e envia `X-Forwarded-Prefix: /admin`.
- CORS: libera todas as origens/métodos/headers, sem credenciais (`allow-credentials=false`).
- `API_SECURITY_TOKEN_SECRET` (padrão local `local-dev-secret`) precisa ser **o mesmo** do `users`, que assina os JWTs. TTL padrão do token: `168 h` (`API_SECURITY_TOKEN_TTL_HOURS` no `users`).
- Revogação de sessão: `USERS_SERVICE_URL` (padrão local `http://localhost:8181`), `INTERNAL_TOKEN` (igual ao `users`; obrigatório em produção) e `API_SECURITY_SESSION_CACHE_TTL_SECONDS` (padrão `30`, `0` desliga o cache). Timeout da consulta: `USERS_SERVICE_TIMEOUT_MS` (padrão `3000`).
- Logs/actuator: `health,info,metrics,loggers,logfile` e `logging.file.name=${LOG_FILE:/tmp/app.log}`; `server.max-http-request-header-size=64KB`; `server.forward-headers-strategy=framework`.

## Fluxo de autenticação (`JwtAuthFilter`, ordem `-100`)

1. Resolve o serviço pelo host da rota (`lb://budgets` → `budgets`) e calcula o caminho sem o prefixo do serviço.
2. **Rotas internas**: qualquer caminho `/internal`, `/internal/**` ou que contenha `/internal/` retorna **404** no gateway, mesmo com token válido.
3. **Rotas públicas** (sem JWT): `/ping` e `/ping/**`; endpoints públicos de auth (`/auth/login`, `/auth/register`, `/auth/apps/request`, `/auth/apps/confirm`, `/auth/password/forgot`, `/auth/password/reset`); `/confirm/**` (confirmação de cadastro); `/budgets/public/**` no serviço `budgets` (caminho externo `/budgets/budgets/public/**`); callback OAuth do Strava no serviço `fitness` (`/fitness/strava/callback`, prefixo removido para `/strava/callback`, e `/health/strava/callback` — somente o callback; `status/connect/sync/disconnect` seguem autenticados); webhooks do Stripe no serviço `payments` (`/payments/webhooks/stripe`, `/webhooks/stripe`, `/payments/webhooks/stripe/connect` e `/webhooks/stripe/connect` — somente esses caminhos; as demais rotas do `payments`, incluindo `connect/**`, `subscriptions/**` e `admin/**`, seguem autenticadas e `/internal/**` continua bloqueado); todo o serviço `admin` (que exige login próprio por sessão antes de expor a UI/API); qualquer caminho contendo `swagger` ou iniciando em `/v3/api-docs`. Em rotas públicas, `X-User-ID`, `X-User-Roles` e `X-App-Scope` enviados pelo cliente são removidos.
4. Demais rotas exigem `Authorization: Bearer <token>`; token ausente, inválido/expirado ou sem `sub` → **401**.
5. **Sessão atual** (exceto `users`, que valida status/`tokenVersion` na própria `SecurityFilter`): o `sub` precisa ser UUID e o gateway consulta `GET /internal/sessions/{id}` no `users` (com `X-Internal-Token`) validando `status=OK` e `tokenVersion == ver` do JWT. Resultado: `VALID` segue o fluxo; `REVOKED` (usuário bloqueado/excluído, versão divergente ou inexistente) → **401**; falha ao consultar o `users` (erro/timeout/token interno ausente) → **503** (falha fechada). A consulta é cacheada por usuário por `API_SECURITY_SESSION_CACHE_TTL_SECONDS` (padrão `30 s`, máximo de 10 mil entradas); um token com `ver` maior que o cache força nova consulta (ex.: senha trocada e novo login).
6. **Escopo**:
   - Serviços com `AppScope` (`budgets`, `shops`, `finances`, `study`, `fitness`): exige `aud` igual ao app e role permitida (`AppScope.allows`, com `ADMIN` passando em todos). Caso contrário → **403**.
   - `users` é exceção intencional: o gateway exige apenas um JWT válido (sem restringir `aud`/role) porque o serviço é compartilhado por todos os produtos; a proteção administrativa fica no próprio `users` (`@OnlyAdmin`/`@PreAuthorize`, 403 para não-ADMIN).
   - `tasks` é compartilhado: aceita token de `BUDGETS` ou `STUDY` com a role correspondente e injeta `X-App-Scope` com o app do token; qualquer outro `aud`/role → **403**.
   - `assistant` só aceita token `FINANCES` de usuário com role `ADMIN` e injeta `X-App-Scope=FINANCES`.
   - `notifications`: as rotas `/admin/**` (externas `/notifications/admin/**`) exigem a role `ADMIN`; as demais seguem só o JWT válido.
   - `payments` não mapeia `AppScope` (intencional: o serviço é interno, chamado pelo `budgets` via `/internal/**`, e recebe os webhooks públicos do Stripe — assinaturas e Connect; as rotas diretas de Connect e assinaturas continuam exigindo JWT válido no gateway e são revalidadas pelo próprio serviço).
7. Injeta `X-User-ID` (subject), `X-User-Roles` (CSV) e `X-App-Scope` (quando aplicável), sobrescrevendo valores do cliente, e registra log de auditoria via `common.Logger`.

### Revogação de sessão

Bloqueio, exclusão, troca de senha, mudança de roles e "sair de todas as sessões" incrementam `tokenVersion` no `users` e passam a valer no gateway em até `API_SECURITY_SESSION_CACHE_TTL_SECONDS` (padrão 30 s), em vez de esperar o JWT expirar. Com `users` indisponível o gateway responde **503** (fail-closed) e não grava cache de falha; respostas `404` são cacheadas como sessão revogada. Veja [`regras-negocio.md`](../regras-negocio.md).

### Admin do Spring Boot Admin

A rota `admin` não passa pela validação de JWT do gateway porque o Spring Boot Admin usa sua própria sessão (formulário `/login`, credenciais em `ADMIN_MONITOR_USER`/`ADMIN_MONITOR_PASSWORD` no serviço `admin`). O gateway apenas remove o prefixo `/admin` e injeta `X-Forwarded-Prefix: /admin` para a UI e o login funcionarem sob o proxy; a UI e a API do admin respondem redirecionamento para `/login` sem sessão válida. Em produção o nginx sobrescreve `/admin` com 404 e o acesso é feito por túnel SSH para a porta `9091` (veja [`admin/README.md`](../admin/README.md)).

## Testes

```bash
mvn -pl gateway -am test
```

`JwtAuthFilterTest` cobre ordem do filtro, rotas públicas (incluindo o link público real do orçamento `/budgets/budgets/public/{token}` e o callback do Strava em `/fitness/strava/callback` e `/health/strava/callback`), remoção de headers forjados, escopos de `tasks`/`assistant`, bloqueio de `/internal/**`, 401/403/503, exigência de JWT/role nas demais rotas do Strava e do `payments` (incluindo os webhooks públicos só no serviço `payments` e as rotas de Connect/assinaturas seguindo autenticadas), validação de sessão (`ver`, `sub` não-UUID, revogação, indisponibilidade e exceção do serviço `users`) e injeção de identidade. `CachedSessionValidatorTest` cobre cache/TTL, revogação, falha fechada e versão mais nova; `HttpUsersSessionClientTest` cobre parsing, `X-Internal-Token`, `404`, erro HTTP e payload inválido.
