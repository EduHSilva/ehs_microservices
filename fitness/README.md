# Fitness

Serviço do produto EHS Fitness, escrito em **Go 1.26** (módulo `health`): treinos, dieta, agenda, planos de periodização, configurações/histórico diário e vínculo aluno ↔ profissional (personal/nutricionista).

## Configuração e inicialização

- Porta: lida de `PORT` (ou `SERVICE_PORT`; padrão `8080`; no compose `9090`).
- Banco PostgreSQL `health` via `DATABASE_URL` (compose: `postgres://...@postgres:5432/health?sslmode=disable`).
- No boot: migrações SQL (`config/migrations`), seeds de exercícios/alimentos (TACO) e instalação da função `lgpd_purge_user` (se falhar, o serviço **não sobe**).
- Registro no Eureka (`EUREKA_URL`, `SERVICE_NAME=FITNESS`, `SERVICE_HOST`, `SERVICE_PORT`) com heartbeat; job horário expira convites/links vencidos.
- RabbitMQ (`RABBITMQ_URL`, `NOTIFICATIONS_QUEUE`) para publicar convites de aluno (`EmailType.FITNESS_INVITE`) e consumir o contrato de notificações.
- Integração interna com `users`: `USERS_SERVICE_URL` + `INTERNAL_TOKEN` (`X-Internal-Token`) nos endpoints `/internal/profiles*` (busca por ids, papel e e-mail; se o `users` falhar, operações dependentes retornam 503). As consultas por id, e-mail e papel (`by-role`, usada pelo diretório de profissionais) têm cache em memória de 60 s; erros não são cacheados.
- Links/convites: `SERVER_URL`, `FITNESS_INVITE_PATH` (padrão `/app/fitness/?invite=`), `FITNESS_INVITE_TTL_HOURS` (padrão `168`).
- Strava (opcional): `STRAVA_CLIENT_ID`, `STRAVA_CLIENT_SECRET`, `STRAVA_TOKEN_ENCRYPTION_KEY` (base64 de 32 bytes; gerar com `openssl rand -base64 32`), `STRAVA_REDIRECT_URI` (padrão `${SERVER_URL}/fitness/strava/callback`), `STRAVA_RETURN_PATH` (padrão `/app/fitness/`), `STRAVA_SYNC_DAYS` (padrão `30`, máximo `365`). Overrides de URL usados só em testes: `STRAVA_API_BASE_URL` (`https://www.strava.com/api/v3`), `STRAVA_OAUTH_BASE_URL` (`https://www.strava.com/oauth`). Sem credenciais/chave válidas a integração fica desabilitada (`status.configured=false`; `connect/sync/callback` retornam 503 ou redirecionam com erro).
- Outras variáveis: `SWAGGER_PUBLIC_URL` (URL do Swagger no Eureka; padrão `SERVER_URL + /fitness/swagger/index.html`), `APP_TIMEZONE` (padrão `America/Sao_Paulo`; decidem o "hoje" de treinos/dieta), `EXERCISES_API_HOST` / `EXERCISES_API_KEY` (base externa de exercícios, opcional), `NOTIFICATIONS_QUEUE`.
- CORS liberado (`*`, métodos `GET/POST/PUT/PATCH/DELETE`), localização por `Accept-Language` (`en` padrão, `pt` suportado).
- Health: `GET /actuator/health` → `{"status":"UP"}`. Swagger via gateway: `/fitness/swagger/index.html` (interno `/swagger/*any`).
- Expoe rotas na raiz internamente; no gateway ficam sob `/fitness/**` e também há o alias `/health/**` (que remove o prefixo `/health`).

## Autorização e vínculos aluno ↔ profissional

- O gateway valida JWT, `aud=FITNESS` e role `HEALTH_USER`, `HEALTH_PERSONAL` ou `HEALTH_NUTRITIONIST` (ou `ADMIN`) e injeta `X-User-ID`/`X-User-Roles`.
- O plano (treino, agenda, periodização, refeições) pertence ao **aluno** (`student_id`); o request pode informar `student_id` (query/body), ausente = o próprio usuário.
- `ReadTarget`: o aluno acessa os próprios dados; um profissional acessa os de um aluno com vínculo **ativo** no domínio da chamada e role correspondente (`HEALTH_PERSONAL` para treinos, `HEALTH_NUTRITIONIST` para dieta). Sem vínculo/role → 404/403.
- `WriteTarget`: aluno escreve nos próprios dados, exceto quando há profissional ativo no domínio (nesse caso o plano fica somente leitura para o aluno); profissional precisa de role do domínio + vínculo ativo + aluno elegível (perfil ativo com role `HEALTH_USER` no `users`; se o aluno deixou de ser elegível, os vínculos são encerrados e retorna 404).
- Configurações e acompanhamento diário (`/config/*`) são privados do aluno (`AnyDomainTarget` para leitura/escrita própria; aluno sempre pode ler/escrever o próprio histórico/config).
- Links/convites (`status PENDING/ACTIVE/...`, validade em horas) são gerenciados pelo aluno/profissional; expiração é processada horariamente e ao consultar; convite envia e-mail via RabbitMQ.

## Rotas

Todas as rotas abaixo aceitam o prefixo externo `/fitness` (ex.: `GET /fitness/workouts`):

### Treinos (`workout.go`)

`GET workouts`, `GET/POST/PUT/DELETE workout`, `PUT workout/load`, `PUT/GET workout/log`, `GET workout/logs`, `POST workout/log/load`, `GET workout/log/loads`, `GET/PUT workouts/week`, `GET/POST/PUT workout/exercises`.

### Dieta (`diet.go`)

`GET/POST/PUT/DELETE diet/meal/food`, `POST/PUT/DELETE/GET diet/meal`, `GET diet/meals`.

- `GET diet/meal/food?query=&mine=` busca no catálogo global (TACO + complemento) e na biblioteca pessoal do usuário autenticado (`author_id` nulo = global; preenchido = do autor), priorizando os próprios; `mine=true` lista somente os alimentos do usuário. A resposta traz `custom: true` para alimentos próprios.
- `POST diet/meal/food`, `PUT diet/meal/food?id=`, `DELETE diet/meal/food?id=` gerenciam a biblioteca pessoal (nome + macros por 100 g: `calories`, `protein`, `carbs`, `fat`, `fiber`). Validação: nome 1–120 caracteres, macros entre 0 e 9999,99, nome único por autor (ignorando caixa) e edição/exclusão restritas ao autor (alimento global ou de outro usuário → 404). Exclusão lógica; refeições antigas continuam exibindo o alimento.
- `POST/PUT diet/meal` aceitam apenas alimentos do catálogo global, próprios do usuário que salva ou já presentes na refeição em edição; qualquer outro id → 400 (`invalidFood`).

### Configuração e histórico (`config.go`)

`GET/PUT /config/user`, `GET/PUT /config/history`.

### Planos (`plan.go`)

`GET/POST plans`, `GET/PUT/DELETE plans/:id`, `POST plans/:id/activate`.

### Alunos e vínculos (`student.go`)

`GET/POST students`, `GET students/:id`, `GET students/links`, `GET students/invites`, `POST students/invites/accept`, `POST students/invites/decline`, `POST students/invites/:id/resend`, `DELETE students/invites/:id`, `PATCH students/links/:id`, `DELETE students/links/:id`.

### Profissionais (`professional.go`)

`GET professionals` — agrega perfis ativos com role `HEALTH_PERSONAL`/`HEALTH_NUTRITIONIST` via `users` (`by-role`), com deduplicação de quem tem as duas roles; retorna 503 se o `users` falhar.

### Strava (`strava.go`)

Todas as rotas são do próprio usuário autenticado (`X-User-ID`); nunca aceitam `student_id`.

- `GET /strava/status` — `{configured, connected, athleteId?, athleteName?, scope?, connectedAt?, lastSyncedAt?}`; nunca devolve tokens. Funciona mesmo sem env do Strava (`configured=false`).
- `POST /strava/connect` — gera `state` aleatório de uso único (TTL 10 min, tabela `strava_oauth_states`) e devolve `{authorizeUrl, expiresAt}` para o frontend abrir no navegador (`response_type=code`, `scope=activity:read_all`). POST evita vazamento de state via URL/CSRF. Sem configuração → 503.
- `GET /strava/callback?code=&state=&scope=&error=` — **público** (o Strava redireciona o navegador sem JWT; liberado no gateway só nesse caminho). Valida/consome o state (single-use, expira em 10 min), troca `code` por tokens em `/oauth/token`, criptografa access/refresh tokens (AES-256-GCM, nonce aleatório, chave `STRAVA_TOKEN_ENCRYPTION_KEY`) e salva a conexão com atleta/expiração. Redireciona 302 para `${SERVER_URL}${STRAVA_RETURN_PATH}` com `strava=connected` ou `strava=error` (nunca expõe segredos).
- `POST /strava/sync` — sync manual: exige conexão; renova o token via `refresh_token` quando expirado/perto de expirar (persistindo tokens criptografados; refresh recusado com 401/400 limpa a conexão e retorna 409 pedindo reconexão). Busca `GET /athlete/activities` paginado (`per_page=100&page=N&after=now-SYNC_DAYS*86400`, stop em página vazia/curta ou 10 páginas), filtra cardio pela whitelist, faz upsert por `(user_id, strava_activity_id)` (sync repetido não duplica; alterações atualizam minutos/data/tipo) e recalcula `histories.strava_cardio` por data afetada (inclui datas antes não-zero que voltaram a zero; cria o dia se faltar) em transação, sem tocar no cardio manual. Resposta: `{imported, updated, totalSynced, datesAffected, totalStravaCardio}`. 429 do Strava → 429; 401/403 → 409 reconectar; falha de rede/5xx → 503.
- `DELETE /strava/disconnect` — remove tokens/conexão, apaga as atividades importadas do usuário, zera `histories.strava_cardio` (o cardio manual em `histories.cardio` permanece) e remove states pendentes. Idempotente.

Regras de negócio da integração:

- **Composição do cardio**: `histories.cardio` é o cardio **manual**; `histories.strava_cardio` é a soma dos minutos de cardio importados no dia. `GET/PUT /config/history` devolve `cardio = manualCardio + stravaCardio`, além de `manualCardio` e `stravaCardio` (campos antigos preservados). `PUT /config/history` grava apenas o cardio manual (`cardio` do body).
- **Data**: usa os 10 primeiros caracteres de `start_date_local` (`YYYY-MM-DD`), sem conversão de timezone — o dia é o local do atleta, independente do fuso do servidor.
- **Duração**: `moving_time` (segundos) convertido para minutos (`float64`, arredondado em 2 casas) e somado por data local.
- **Whitelist de cardio**: `Run`, `TrailRun`, `VirtualRun`, `Ride`, `MountainBikeRide`, `GravelRide`, `VirtualRide`, `EBikeRide`, `EMountainBikeRide`, `Handcycle`, `Velomobile`, `Wheelchair`, `Walk`, `Hike`, `Swim`, `Elliptical`, `StairStepper`, `Rowing`, `Kayaking`, `Canoeing`, `HIIT`, `RockClimbing`, `Snowshoe`, `NordicSki`, `BackcountrySki`, `RollerSki`, `InlineSkate`. Força/musculação, yoga, pilates, workout, crossfit, meditation, mobility, golfe e tipos desconhecidos são ignorados (não sincronizam). Usa `sport_type` com fallback para `type`.
- **Limitações atuais**: apenas sync manual (sem webhooks nem cron); sem reconciliação de atividades removidas/editadas no Strava após o sync (o upsert só atualiza o que vier na janela); atividades individuais ficam em `strava_activities` com origem Strava para auditoria/anti-dupla-contagem; rate limit do Strava (100/15 min, 1000/dia) é respeitado com erro 429, sem retry automático. Evoluções: webhooks (create/update/delete/deauthorize), sync agendado, reconciliação e exibição das atividades individuais no frontend.

## Banco e LGPD

Banco `health`; migrações no boot; seed de exercícios e alimentos TACO. Os catálogos globais (`foods` com `author_id` nulo e `exercises`) nunca são apagados pela LGPD; a purga remove apenas alimentos da biblioteca pessoal (`foods.author_id = p_user_id`). A função `lgpd_purge_user` cobre treinos, refeições, configs, históricos, biblioteca pessoal de alimentos e vínculos, e é verificada pelo teste `config/lgpd_purge_test.go` (`go test ./...` no CI).

## Testes

```bash
cd fitness
go test ./...
```

Cobrem handlers/serviços, diretório de profissionais (dedupe de roles, filtro de inativos, integração desabilitada e 503), cliente `users` (cache/expiração/erros e token interno), biblioteca pessoal de alimentos, links, migrações, seeds, purga LGPD, cobertura de tabelas de domínio, criptografia de tokens, cliente HTTP do Strava (httptest), OAuth/sync com store fake, paginação/dedupe, mapeamento de erros (429/401/rede), composição do histórico e handlers do Strava.
