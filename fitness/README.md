# Fitness

Serviço do produto EHS Fitness, escrito em **Go 1.26** (módulo `health`): treinos, dieta, agenda, planos de periodização, configurações/histórico diário e vínculo aluno ↔ profissional (personal/nutricionista).

## Configuração e inicialização

- Porta: lida de `PORT` (ou `SERVICE_PORT`; padrão `8080`; no compose `9090`).
- Banco PostgreSQL `health` via `DATABASE_URL` (compose: `postgres://...@postgres:5432/health?sslmode=disable`).
- No boot: migrações SQL (`config/migrations`), seeds de exercícios/alimentos (TACO) e instalação da função `lgpd_purge_user` (se falhar, o serviço **não sobe**).
- Registro no Eureka (`EUREKA_URL`, `SERVICE_NAME=FITNESS`, `SERVICE_HOST`, `SERVICE_PORT`) com heartbeat; job horário expira convites/links vencidos.
- RabbitMQ (`RABBITMQ_URL`, `NOTIFICATIONS_QUEUE`) para publicar convites de aluno (`EmailType.FITNESS_INVITE`) e consumir o contrato de notificações.
- Integração interna com `users`: `USERS_SERVICE_URL` + `INTERNAL_TOKEN` (`X-Internal-Token`) nos endpoints `/internal/profiles*` (busca por ids, papel e e-mail; se o `users` falhar, operações dependentes retornam 503).
- Links/convites: `SERVER_URL`, `FITNESS_INVITE_PATH` (padrão `/app/fitness/?invite=`), `FITNESS_INVITE_TTL_HOURS` (padrão `168`).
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

`GET diet/meal/food`, `POST/PUT/DELETE/GET diet/meal`, `GET diet/meals`.

### Configuração e histórico (`config.go`)

`GET/PUT /config/user`, `GET/PUT /config/history`.

### Planos (`plan.go`)

`GET/POST plans`, `GET/PUT/DELETE plans/:id`, `POST plans/:id/activate`.

### Alunos e vínculos (`student.go`)

`GET/POST students`, `GET students/:id`, `GET students/links`, `GET students/invites`, `POST students/invites/accept`, `POST students/invites/decline`, `POST students/invites/:id/resend`, `DELETE students/invites/:id`, `PATCH students/links/:id`, `DELETE students/links/:id`.

### Profissionais (`professional.go`)

`GET professionals` — agrega perfis ativos com role `HEALTH_PERSONAL`/`HEALTH_NUTRITIONIST` via `users` (`by-role`), com deduplicação de quem tem as duas roles; retorna 503 se o `users` falhar.

## Banco e LGPD

Banco `health`; migrações no boot; seed de exercícios e alimentos TACO (catálogos globais `foods`/`exercises` nunca são apagados pela LGPD). A purga `lgpd_purge_user` cobre treinos, refeições, configs, históricos e vínculos, e é verificada pelo teste `config/lgpd_purge_test.go` (`go test ./...` no CI).

## Testes

```bash
cd fitness
go test ./...
```

Cobrem handlers/serviços, links, migrações, seeds, purga LGPD e cobertura de tabelas de domínio.
