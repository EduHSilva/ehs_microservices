# Fitness

Serviço do produto EHS Fitness, escrito em **Go 1.26** (módulo `health`): treinos, dieta, agenda, planos de periodização, configurações/histórico diário e vínculo aluno ↔ profissional (personal/nutricionista).

## Configuração e inicialização

- Porta: lida de `PORT` (ou `SERVICE_PORT`; padrão `8080`; no compose `9090`).
- Banco PostgreSQL `health` via `DATABASE_URL` (compose: `postgres://...@postgres:5432/health?sslmode=disable`).
- No boot: migrações SQL (`config/migrations`), seeds de exercícios/alimentos (TACO) e instalação da função `lgpd_purge_user` (se falhar, o serviço **não sobe**).
- Registro no Eureka (`EUREKA_URL`, `SERVICE_NAME=FITNESS`, `SERVICE_HOST`, `SERVICE_PORT`) com heartbeat; job horário expira convites/links vencidos.
- RabbitMQ (`RABBITMQ_URL`, `NOTIFICATIONS_QUEUE`) para publicar convites de aluno (`EmailType.FITNESS_INVITE`) e consumir o contrato de notificações.
- Integração interna com `users`: `USERS_SERVICE_URL` + `INTERNAL_TOKEN` (`X-Internal-Token`) nos endpoints `/internal/profiles*` (busca por ids, papel e e-mail; se o `users` falhar, operações dependentes retornam 503). As consultas por id, e-mail e papel (`by-role`, usada pelo diretório de profissionais) têm cache em memória de 60 s; erros não são cacheados.
- Assinatura profissional (plano free x pago) e biblioteca: `PAYMENTS_SERVICE_URL` (padrão `http://localhost:8282` quando a variável não existe; vazio desabilita a consulta; no compose `http://payments:8282`), `INTERNAL_TOKEN` (header `X-Internal-Token`), `FITNESS_ENTITLEMENTS_TIMEOUT_SECONDS` (padrão `3`), `FITNESS_ENTITLEMENTS_CACHE_TTL_SECONDS` (padrão `60`; `0` não cacheia), `FITNESS_ENTITLEMENTS_STALE_SECONDS` (padrão `86400` = 24 h; `0` desliga o fallback), `FITNESS_ENTITLEMENTS_MAX_ENTRIES` (padrão `10000`). O cliente (`integration/entitlements`) nunca falha a chamada e nunca loga token/payload; qualquer erro/timeout/JSON inválido/plano desconhecido cai para o último valor conhecido (até 24 h) ou para `FREE`; sem `PAYMENTS_SERVICE_URL` ou sem `INTERNAL_TOKEN` o serviço sobe normalmente e aplica `FREE` sem chamada de rede.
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
- `ADMIN` (role em `X-User-Roles`) **passa sem limites de plano em todos os apps**: nos gates de assinatura não consulta o `payments` e não é bloqueado por 402. Nas rotas da biblioteca o `ADMIN` continua precisando da role do domínio (`HEALTH_PERSONAL` para treinos, `HEALTH_NUTRITIONIST` para refeições) para acessar a rota; com a role, cria modelos ilimitados (a autoria é o próprio id do chamador).

## Assinatura profissional (free x pago) e gates

Plano do **profissional** (usuário `HEALTH_PERSONAL`/`HEALTH_NUTRITIONIST`); `HEALTH_USER` (aluno) não tem limites próprios.

| Plano | Alunos ativos | Biblioteca |
| --- | --- | --- |
| `FREE` (padrão/fallback) | até **10** | **5** modelos de treino e **5** modelos de refeição |
| `PAY` (R$ 50/mês ou plano Tudo) | ilimitados | ilimitada |

- **Contagem de alunos ativos:** vínculos `ACTIVE` não deletados do profissional (`links`), contando `student_id` distintos. Convite `PENDING` (e `DECLINED`/`REVOKED`/`ENDED`/`EXPIRED`) não conta; o mesmo aluno com o mesmo profissional nos dois domínios (personal + nutricionista) conta **uma vez**; profissionais diferentes contam cada um o seu aluno. O limite de biblioteca conta modelos não deletados por autor e por tipo (treino e refeição separados).
- **Pontos de gate (criação que excederia o limite → 402):**
  - `POST students` (criar convite): bloqueia quando o profissional já tem 10 alunos ativos no free. `PENDING` não conta, então convites pendentes podem coexistir enquanto houver vaga.
  - `POST students/invites/accept`: revalida o limite do **profissional** no aceite (o plano é do profissional, não do aluno que aceita). Se o aluno já estiver ativo com esse profissional no outro domínio, não soma novo aluno e o aceite não é bloqueado. Se o profissional for `ADMIN`, o aceite é liberado.
  - `POST library/workouts`, `POST library/workouts/from-workout`, `POST library/meals`: bloqueiam quando o free já atingiu 5 modelos daquele tipo.
  - Não existe endpoint de vínculo direto (só convite/aceite).
- **Não bloqueados:** leitura/edição/exclusão de modelos, aplicação de modelos (`POST library/.../:id/apply`) e qualquer operação sobre alunos/vínculos já existentes; `resend` de convite também **não** passa pelo gate (apenas reenvia o e-mail/token de um convite `PENDING` existente, não cria convite novo nem vínculo ativo; `decline`/`revoke`/`end`/list/update idem).
- **Corpo do 402 (sem envelope `message`/`data`):**
  `{"code":"PLAN_LIMIT_EXCEEDED","feature":"activeStudents"|"workoutTemplates"|"mealTemplates","limit":10|5,"current":<n>,"message":"<mensagem pt-BR amigável>"}`. `Content-Type: application/json; charset=utf-8`.
- **Resiliência do cliente de entitlements:** `GET {PAYMENTS_SERVICE_URL}/internal/entitlements?userId=<uuid>` com `X-Internal-Token`; cache LRU em memória por usuário (TTL 60 s, máximo 10 mil entradas, entradas expiradas removidas); em erro/timeout (3 s)/status != 200/JSON inválido/plano desconhecido/`FITNESS` ausente usa o último valor conhecido por até 24 h e depois `FREE`; `PAY` com `features.unlimited*`/limites `null` libera; limites ausentes/não positivos caem no default free (nunca libera ilimitado por engano); valores numéricos acima do limite free de `PAY` são tratados como ilimitados; `plan` diferente de `PAY` (ou ausente) → `FREE`. O cliente não loga token nem payload e não impede o boot.

## Rotas

Todas as rotas abaixo aceitam o prefixo externo `/fitness` (ex.: `GET /fitness/workouts`):

### Treinos (`workout.go`)

`GET workouts`, `GET/POST/PUT/DELETE workout`, `PUT workout/load`, `PUT/GET workout/log`, `GET workout/logs`, `POST workout/log/load`, `GET workout/log/loads`, `GET/PUT workouts/week`, `GET/POST/PUT workout/exercises`.

### Dieta (`diet.go`)

`GET/POST/PUT/DELETE diet/meal/food`, `POST/PUT/DELETE/GET diet/meal`, `GET diet/meals`.

- `GET diet/meal/food?query=&mine=` busca no catálogo global (TACO + complemento) e na biblioteca pessoal do usuário autenticado (`author_id` nulo = global; preenchido = do autor), priorizando os próprios; `mine=true` lista somente os alimentos do usuário. A resposta traz `custom: true` para alimentos próprios.
- `POST diet/meal/food`, `PUT diet/meal/food?id=`, `DELETE diet/meal/food?id=` gerenciam a biblioteca pessoal (nome + macros por 100 g: `calories`, `protein`, `carbs`, `fat`, `fiber`). Validação: nome 1–120 caracteres, macros entre 0 e 9999,99, nome único por autor (ignorando caixa) e edição/exclusão restritas ao autor (alimento global ou de outro usuário → 404). Exclusão lógica; refeições antigas continuam exibindo o alimento.
- `POST/PUT diet/meal` aceitam apenas alimentos do catálogo global, próprios do usuário que salva ou já presentes na refeição em edição; qualquer outro id → 400 (`invalidFood`).

### Biblioteca de modelos (`library.go`)

Modelos são **snapshots**: aplicar um modelo cria um treino/refeição novo do aluno copiando todos os campos; não há vínculo entre modelo e cópia (editar/apagar o modelo não altera o aluno e vice-versa). Ownership estrito por `author_id` (modelo de outro profissional ou inexistente → **404**; sem acesso a modelo alheio). Rotas de treino exigem `HEALTH_PERSONAL`; de refeição, `HEALTH_NUTRITIONIST`; sem `X-User-ID` → 401; sem a role do domínio → 403 (inclusive `ADMIN` sozinho). Respostas de sucesso seguem o envelope `{"message":"ok","data":...}`; erros usam `{"code":<http>,"message":"..."}`.

**Modelos de treino**

- `GET /library/workouts` — lista os modelos do profissional autenticado. `data`: array de `WorkoutTemplateResponse`.
- `POST /library/workouts` — cria modelo (gate de biblioteca no free).
  Payload: `{"name":"Treino A","day_of_week":2,"exercises":[{"exercise_id":10,"series":4,"load":20.5,"rest_seconds":90,"repetitions":8,"duration_seconds":0,"notes":"...","technique":"drop_set","technique_sets":3,"drop_percent":20,"rest_pause_seconds":0,"rest_pause_reps":0,"technique_group":0}]}`.
  `day_of_week` aceita o alias `dayOfWeek`; `0` = sem dia fixo; `1..7` = dia da semana. `name` 1–120 caracteres; `exercises` com pelo menos 1 item; `exercise_id` precisa existir no catálogo global (`exercises.author_id` nulo/vazio) ou ser exercício próprio do profissional (senão 400 `invalidExercise`); técnicas seguem as mesmas regras/validações de `POST workout` (drop_set/rest_pause/bi_set; bi-set exige exatamente 2 exercícios com o mesmo `technique_group`; cardio não aceita técnica); posições são atribuídas na ordem do array (1..n); defaults de técnica iguais aos treinos.
- `GET /library/workouts/:id` — devolve um modelo do próprio profissional; `:id` inválido → 400 `invalidId`; de outro autor/inexistente → 404.
- `PUT /library/workouts/:id` — atualiza nome/dia/exercícios (mesmo payload/validações do `POST`); sem gate de plano; modelo de outro autor/inexistente → 404.
- `DELETE /library/workouts/:id` — soft delete do modelo e filhos; sem gate; devolve o modelo removido; de outro autor/inexistente → 404.
- `POST /library/workouts/:id/apply` — copia o modelo para um treino novo do aluno. Body opcional: `{"student_id":"<uuid>","name":"opcional","day_of_week":4}` (alias `dayOfWeek`; `student_id` também pode vir na query `?student_id=` e tem prioridade sobre o body; ausente nos dois → 400 `param: student_id (type: string) is required`). Alvo validado por `WriteTarget` no domínio `PERSONAL` (sem vínculo/role → 403/404/503). `name` vazio/ausente usa o nome do modelo; `day_of_week` ausente usa o dia do modelo; `0` limpa o dia e dispensa conflito de dia; dia > 7 ou nome > 120 → 400. Conflito de nome no aluno → 400 `alreadyExists`; conflito de dia (> 0 já usado por outro treino do aluno) → 400 `dayOfWeek already has a workout`. Copia todos os campos dos exercícios (incluindo técnicas, notas e posições ordenadas), com `author_id` = chamador e `student_id` = aluno-alvo; não é bloqueado pelo limite de biblioteca. Resposta `data`: mesmo formato de `POST /workout` (`id`, `createAt`, `updateAt`, `name`, `dayOfWeek`, `student_id`, `author_id`, `exercises[]`).
- `POST /library/workouts/from-workout` — salva um treino existente do aluno como modelo (snapshot). Payload: `{"workout_id":33,"student_id":"<uuid>","name":"opcional"}` (`student_id` também aceito na query, com prioridade; ausente → 400; `workout_id` obrigatório > 0; `name` ≤ 120). Alvo via `WriteTarget` domínio `PERSONAL`; o treino precisa pertencer ao aluno-alvo (`student_id`), senão 404. Copia nome/dia/exercícios (ordenados por posição) do treino para um modelo novo do chamador (sem vínculo com o treino original) e usa o **mesmo gate** do `POST /library/workouts` (402 `workoutTemplates` no free; `ADMIN` com role de domínio passa). Resposta: `WorkoutTemplateResponse`.

`WorkoutTemplateResponse`: `{"id","createAt","updateAt","name","author_id","day_of_week","exercises":[{"id","exercise_id","name","body_part","target","instructions","load","series","rest_seconds","repetitions","duration_seconds","image_url"?,"notes","position","custom"?,"technique","technique_sets","drop_percent","rest_pause_seconds","rest_pause_reps","technique_group"}]}` (`id` do exercício é o id do catálogo; `custom` indica exercício próprio do profissional).

**Modelos de refeição**

- `GET /library/meals` — lista os modelos do nutricionista autenticado. `data`: array de `MealTemplateResponse`.
- `POST /library/meals` — cria modelo (gate de biblioteca no free). Payload: `{"name":"Café","hour":"08:00","foods":[{"food_id":3,"quantity":100,"observation":"cozido"}]}`. `name` 1–120; `hour` obrigatório (não vazio); ≥ 1 alimento; `food_id` precisa existir no catálogo global (`foods.author_id` nulo) ou ser alimento próprio do profissional (senão 400 `invalidFood`); posições na ordem do array.
- `GET /library/meals/:id` — modelo do próprio nutricionista; `:id` inválido → 400; outro autor/inexistente → 404.
- `PUT /library/meals/:id` — atualiza nome/hora/alimentos (mesmo payload/validações do `POST`); sem gate; outro autor/inexistente → 404.
- `DELETE /library/meals/:id` — soft delete e retorna o modelo removido; sem gate; outro autor/inexistente → 404.
- `POST /library/meals/:id/apply` — copia o modelo para uma refeição nova do aluno. Body opcional `{"student_id":"<uuid>"}` (ou query `?student_id=`; ausente → 400). Alvo via `WriteTarget` domínio `NUTRITIONIST`. Revalida os alimentos do modelo (se algum não estiver mais visível → 400 `invalidFood`); conflito de nome para o mesmo aluno → 400 `alreadyExists`; modelo de outro autor/inexistente → 404; não é bloqueado pelo limite de biblioteca. Copia `name`, `hour` e os alimentos na ordem de `position` mantendo `quantity`/`observation`; `author_id` = chamador. Resposta `data`: mesmo formato de `POST /diet/meal` (`id`, `createAt`, `updateAt`, `name`, `hour`, `student_id`, `author_id`, `foods[]`).

`MealTemplateResponse`: `{"id","createAt","updateAt","name","hour","author_id","foods":[{"tag_id","food_id","food_name","quantity","observation","calories","protein","carbs","fat","fiber","portion_label","portion_grams","position"}]}` (`tag_id` legado espelha `food_id`).

**Erros da biblioteca:** 401 sem `X-User-ID`; 403 sem role do domínio; 404 modelo/treino inexistente ou de outro profissional; 400 payload inválido, `invalidId`, `alreadyExists`, `dayOfWeek already has a workout`, `invalidExercise`, `invalidFood`; 402 `PLAN_LIMIT_EXCEEDED` no `POST` de modelos quando o free já atingiu o limite; 500 erro inesperado (mensagem genérica, sem vazar detalhes). `from-meal` (salvar refeição existente como modelo) não foi implementado nesta fase; a criação manual de modelos de refeição e o `apply` estão disponíveis.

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

Banco `health`; migrações no boot (`config/migrations`; a biblioteca entra na `0004_library.sql` com `workout_templates`, `workout_template_exercises`, `meal_templates` e `meal_template_foods`); seed de exercícios e alimentos TACO. Os catálogos globais (`foods` com `author_id` nulo e `exercises`) nunca são apagados pela LGPD; a purga remove apenas alimentos da biblioteca pessoal (`foods.author_id = p_user_id`). A função `lgpd_purge_user` cobre treinos, refeições, configs, históricos, biblioteca pessoal de alimentos, vínculos e a biblioteca de modelos do profissional (filhos antes dos pais e modelos antes de `foods`, todos escopados por `author_id = p_user_id`), e é verificada pelo teste `config/lgpd_purge_test.go` (`go test ./...` no CI).

## Testes

```bash
cd fitness
go test ./...
```

Cobrem handlers/serviços, diretório de profissionais (dedupe de roles, filtro de inativos, integração desabilitada e 503), cliente `users` (cache/expiração/erros e token interno), biblioteca pessoal de alimentos, links, migrações, seeds, purga LGPD (incluindo a biblioteca de modelos e preservação dos catálogos globais), cobertura de tabelas de domínio, criptografia de tokens, cliente HTTP do Strava (httptest), OAuth/sync com store fake, paginação/dedupe, mapeamento de erros (429/401/rede), composição do histórico e handlers do Strava. A fase de assinatura/biblioteca adiciona: cliente de entitlements (TTL 60 s, fallback 24 h, timeout, token/URL, JSON inválido/desconhecido → FREE, sem config → FREE, LRU), gates de alunos (limite 10, PENDING não conta, dedupe por profissional entre domínios, aluno com personal + nutricionista, pago/ADMIN liberam, falha do payments cai para free), biblioteca (CRUD/autorização/ownership, limite 5 por tipo no free, pago/ADMIN ilimitados, snapshot, `apply` copiando campos, conflitos de nome/dia, `from-workout`, validações e corpo 402 exato) e testes do helper do 402.
