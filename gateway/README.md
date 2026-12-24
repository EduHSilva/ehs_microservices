# Gateway

API gateway reativo (**Spring Cloud Gateway WebFlux**) e única porta de entrada das APIs na arquitetura Docker. Valida o JWT, aplica o escopo de aplicação/role, remove headers de identidade forjados e encaminha a requisição ao serviço descoberto no Eureka.

## Configuração

- Porta: `8080` (`spring.application.name=gateway`).
- `spring.cloud.gateway.server.webflux.discovery.locator.enabled=true` (service id em minúsculas): cada serviço registrado (`users`, `budgets`, `finances`, `assistant`, `tasks`, `study`, `fitness`, `notifications`, `payments`) vira rota `/<servico>/**`; o prefixo é removido antes de chegar ao serviço.
- Rotas explícitas:
  - `/health`, `/health/**` → `lb://fitness`, `RewritePath` remove `/health` (alias para as rotas do `fitness`).
  - `/admin`, `/admin/**` → `lb://admin`, `RewritePath` remove `/admin`.
- CORS: libera todas as origens/métodos/headers, sem credenciais (`allow-credentials=false`).
- `API_SECURITY_TOKEN_SECRET` (padrão local `local-dev-secret`) precisa ser **o mesmo** do `users`, que assina os JWTs. TTL padrão do token: `168 h` (`API_SECURITY_TOKEN_TTL_HOURS` no `users`).
- Revogação de sessão: `USERS_SERVICE_URL` (padrão local `http://localhost:8181`), `INTERNAL_TOKEN` (igual ao `users`; obrigatório em produção) e `API_SECURITY_SESSION_CACHE_TTL_SECONDS` (padrão `30`, `0` desliga o cache). Timeout da consulta: `USERS_SERVICE_TIMEOUT_MS` (padrão `3000`).
- Logs/actuator: `health,info,metrics,loggers,logfile` e `logging.file.name=${LOG_FILE:/tmp/app.log}`; `server.max-http-request-header-size=64KB`; `server.forward-headers-strategy=framework`.

## Fluxo de autenticação (`JwtAuthFilter`, ordem `-100`)

1. Resolve o serviço pelo host da rota (`lb://budgets` → `budgets`) e calcula o caminho sem o prefixo do serviço.
2. **Rotas internas**: qualquer caminho `/internal`, `/internal/**` ou que contenha `/internal/` retorna **404** no gateway, mesmo com token válido.
3. **Rotas públicas** (sem JWT): `/ping` e `/ping/**`; endpoints públicos de auth (`/auth/login`, `/auth/register`, `/auth/apps/request`, `/auth/apps/confirm`, `/auth/password/forgot`, `/auth/password/reset`); `/confirm/**` (confirmação de cadastro); `/budgets/public/**` no serviço `budgets` (caminho externo `/budgets/budgets/public/**`); callback OAuth do Strava no serviço `fitness` (`/fitness/strava/callback`, prefixo removido para `/strava/callback`, e `/health/strava/callback` — somente o callback; `status/connect/sync/disconnect` seguem autenticados); webhook do Stripe no serviço `payments` (`/payments/webhooks/stripe` e `/webhooks/stripe` — somente esse caminho; as demais rotas do `payments` seguem autenticadas e `/internal/**` continua bloqueado); todo o serviço `admin`; qualquer caminho contendo `swagger` ou iniciando em `/v3/api-docs`. Em rotas públicas, `X-User-ID`, `X-User-Roles` e `X-App-Scope` enviados pelo cliente são removidos.
4. Demais rotas exigem `Authorization: Bearer <token>`; token ausente, inválido/expirado ou sem `sub` → **401**.
5. **Sessão atual** (exceto `users`, que valida status/`tokenVersion` na própria `SecurityFilter`): o `sub` precisa ser UUID e o gateway consulta `GET /internal/sessions/{id}` no `users` (com `X-Internal-Token`) validando `status=OK` e `tokenVersion == ver` do JWT. Resultado: `VALID` segue o fluxo; `REVOKED` (usuário bloqueado/excluído, versão divergente ou inexistente) → **401**; falha ao consultar o `users` (erro/timeout/token interno ausente) → **503** (falha fechada). A consulta é cacheada por usuário por `API_SECURITY_SESSION_CACHE_TTL_SECONDS` (padrão `30 s`, máximo de 10 mil entradas); um token com `ver` maior que o cache força nova consulta (ex.: senha trocada e novo login).
6. **Escopo**:
   - Serviços com `AppScope` (`budgets`, `finances`, `study`, `fitness`): exige `aud` igual ao app e role permitida (`AppScope.allows`, com `ADMIN` passando em todos). Caso contrário → **403**.
   - `users` é exceção intencional: o gateway exige apenas um JWT válido (sem restringir `aud`/role) porque o serviço é compartilhado por todos os produtos; a proteção administrativa fica no próprio `users` (`@OnlyAdmin`/`@PreAuthorize`, 403 para não-ADMIN).
   - `tasks` é compartilhado: aceita token de `BUDGETS` ou `STUDY` com a role correspondente e injeta `X-App-Scope` com o app do token; qualquer outro `aud`/role → **403**.
   - `assistant` só aceita token `FINANCES` com role `FINANCES` (ou `ADMIN`) e injeta `X-App-Scope=FINANCES`.
   - `notifications`: as rotas `/admin/**` (externas `/notifications/admin/**`) exigem a role `ADMIN`; as demais seguem só o JWT válido.
   - `payments` não mapeia `AppScope` (intencional: o serviço é interno, chamado pelo `budgets` via `/internal/**`, e só recebe o webhook público do Stripe; não há endpoints de cliente direto).
7. Injeta `X-User-ID` (subject), `X-User-Roles` (CSV) e `X-App-Scope` (quando aplicável), sobrescrevendo valores do cliente, e registra log de auditoria via `common.Logger`.

### Revogação de sessão

Bloqueio, exclusão, troca de senha, mudança de roles e "sair de todas as sessões" incrementam `tokenVersion` no `users` e passam a valer no gateway em até `API_SECURITY_SESSION_CACHE_TTL_SECONDS` (padrão 30 s), em vez de esperar o JWT expirar. Com `users` indisponível o gateway responde **503** (fail-closed) e não grava cache de falha; respostas `404` são cacheadas como sessão revogada. Veja [`regras-negocio.md`](../regras-negocio.md).

### Admin público

A rota `admin` é liberada sem autenticação no gateway (e o nginx de dev publica `/admin`). Em produção o nginx sobrescreve `/admin` com 404 e o acesso é feito por túnel SSH; antes de qualquer exposição adicional, proteger o Spring Boot Admin (Basic Auth/sessão ou restrição de rede).

## Testes

```bash
mvn -pl gateway -am test
```

`JwtAuthFilterTest` cobre ordem do filtro, rotas públicas (incluindo o link público real do orçamento `/budgets/budgets/public/{token}` e o callback do Strava em `/fitness/strava/callback` e `/health/strava/callback`), remoção de headers forjados, escopos de `tasks`/`assistant`, bloqueio de `/internal/**`, 401/403/503, exigência de JWT/role nas demais rotas do Strava e do `payments` (incluindo o webhook público só no serviço `payments`), validação de sessão (`ver`, `sub` não-UUID, revogação, indisponibilidade e exceção do serviço `users`) e injeção de identidade. `CachedSessionValidatorTest` cobre cache/TTL, revogação, falha fechada e versão mais nova; `HttpUsersSessionClientTest` cobre parsing, `X-Internal-Token`, `404`, erro HTTP e payload inválido.
