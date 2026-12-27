# Users

Serviço de identidade e contas da plataforma: cadastro/confirmação, login local ou Google, emissão/renovação de JWT, roles, vínculo de acesso a aplicativos, empresas e perfis internos consultados por outros serviços.

## Configuração

- Porta: `8181`; banco `users` (PostgreSQL, Flyway, `ddl-auto=validate`).
- Swagger: `/users/swagger-ui/index.html` (via gateway) / docs `/v3/api-docs` interno.
- RabbitMQ: publica na fila `default.notifications` (`EmailDTO`) para confirmação de cadastro, vínculo de app, reset de senha e reenvio.
- Variáveis principais: `SPRING_DATASOURCE_*`, `SPRING_RABBITMQ_*`, `API_SECURITY_TOKEN_SECRET` (igual ao gateway), `API_SECURITY_TOKEN_TTL_HOURS` (padrão `168`), `INTERNAL_TOKEN`, `GOOGLE_CLIENT_ID`, `SERVER_URL`, `APP_ACCESS_PATH`, `PASSWORD_RESET_PATH`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `ADMIN_CPF` (CPF do admin criado pelo seed inicial; padrão de dev `52998224725`, só é validado quando o admin ainda não existe).

## Autenticação (`/users/auth/...`)

| Método | Rota | Descrição |
| --- | --- | --- |
| `POST` | `/auth/register` | Cadastro (`email`, `username`, `password`, `cpf`, `role`, `companyID`, `tokenGmail` opcional). A ordem de validação é: (1) formato do `cpf`, obrigatório para qualquer role (11 dígitos, normalizado e validado pelos dígitos verificadores; inválido → **400** `CPF inválido: informe 11 dígitos válidos`); (2) CPF repetido entre contas não `DELETED` → **409** `CPF já cadastrado`, inclusive quando o e-mail também já existe; (3) e-mail já existente (com CPF livre) → **202** genérico, sem criar conta nem enviar e-mail. Quando `tokenGmail` é informado: token válido com `email_verified = true` e e-mail Google normalizado igual ao `email` informado (token inválido/não verificado → **400** `Token do Google inválido`; e-mail divergente → **400** `Use a conta Google com o mesmo e-mail informado no cadastro.`; `sub` de outra conta → **409** `Conta Google já vinculada a outro usuário`). Cadastro válido responde **202** com mensagem genérica, cria `WAITING_CONFIRMATION` e envia e-mail de confirmação. |
| `POST` | `/auth/login` | Login (`email`, `password`, `tokenGmail`, `app`, `role`). Retorna `LoginResponseDTO` (`id`, `username`, `email`, `lastLogin`, `token`, `roles`, `apps`, `cpf`, `googleLinked`, `googleEmail`). O campo `email` aceita e-mail ou CPF (com ou sem máscara): com `@` é normalizado (trim + lowercase); sem `@` é normalizado para dígitos e precisa ser CPF válido de conta não `DELETED`. CPF/e-mail desconhecido, CPF inválido ou senha errada → **401** `E-mail/CPF ou senha inválidos`. Sem `tokenGmail`: `email` ausente/em branco → **400** `Informe e-mail ou CPF e senha`; `password` ausente/em branco → **400** `Informe a senha`. Com `tokenGmail` (exige `email_verified = true`; senão **400** `Token do Google inválido`): `sub` já vinculado → login Google normal (ignora `password`); `sub` não vinculado cujo e-mail Google verificado pertence a conta não `DELETED` com status `OK` → **409** `Já existe uma conta com este e-mail. Confirme sua senha para vincular o Google e entrar.` com `data.code = GOOGLE_LINK_REQUIRED`; sem conta correspondente → **401** `Conta Google não vinculada. Entre com e-mail e senha e vincule o Google no seu perfil.`. Com `tokenGmail` + `password` não vazia, o login Google não vinculado valida a senha BCrypt da conta de mesmo e-mail (errada → **400** `Senha incorreta. Tente novamente.`), aplica os conflitos do vínculo (**409** `Já existe uma conta Google vinculada. Desvincule antes de vincular outra.` ou `Conta Google já vinculada a outro usuário`), vincula o Google e segue o login normal. Se a conta ainda não tem a role do app, envia link de vínculo e responde **202 sem token**. **403** = conta inativa, app `ADMIN` ou role incompatível. |
| `GET` | `/auth/me` | Autenticado. Retorna o usuário (`LoginResponseDTO`, incluindo `cpf`, `googleLinked` e `googleEmail` do próprio usuário) e um **token renovado** (expiração deslizante) para o mesmo `aud` do token atual. |
| `PUT` | `/auth/password` | Autenticado. Troca de senha (`currentPassword`, `newPassword` ≥ 8 e diferente); senha atual errada → **400**. Incrementa `tokenVersion` e devolve token novo. |
| `POST` | `/auth/password/forgot` | Inicia reset por e-mail (somente e-mail, não aceita CPF); responde **202** genérico. Token de ação válido por 30 min, uso único. |
| `POST` | `/auth/password/reset` | Redefine a senha com `token` + `newPassword`; nova senha igual à atual (BCrypt) → **400** `A nova senha deve ser diferente da atual`; incrementa `tokenVersion`. |
| `POST` | `/auth/apps/request` | Solicita vínculo de acesso a outro app (`email`, `app`, `role` opcional); responde **202** genérico. |
| `POST` | `/auth/apps/confirm` | Confirma o vínculo com o token enviado por e-mail. |
| `POST` | `/auth/logout-all` | Autenticado. Invalida sessões incrementando `tokenVersion`. |
| `POST` | `/auth/google/link` | Autenticado. Vincula a conta Google pelo `sub` do ID token (`tokenGmail`, write-only). Exige token válido com `email_verified = true` (senão **400** `Token do Google inválido`) e e-mail Google normalizado igual ao e-mail normalizado da conta (divergente → **400** `Use uma conta Google com o mesmo e-mail da sua conta EHS.`). Idempotente ao reenviar o mesmo `sub`; usuário já vinculado a outro Google → **409** `Já existe uma conta Google vinculada. Desvincule antes de vincular outra.`; `sub` de outro usuário → **409** `Conta Google já vinculada a outro usuário`. |
| `DELETE` | `/auth/google/unlink` | Autenticado. Desvincula o Google (idempotente se não houver vínculo). Conta sem senha local (legada criada só via Google) → **409** `Defina uma senha antes de desvincular o Google: a conta ficaria sem método de acesso`. |

Login com Google exige `email_verified = true` e não há provisionamento automático de conta. Conta com `sub` já vinculado entra pelo login Google normal; `sub` não vinculado cujo e-mail Google verificado coincide com o de uma conta não `DELETED` `OK` recebe **409** com `data.code = GOOGLE_LINK_REQUIRED` e a mensagem `Já existe uma conta com este e-mail. Confirme sua senha para vincular o Google e entrar.` (o front então reenvia `tokenGmail` + `password` para vincular e entrar). Nesse login com senha, a senha errada retorna **400** `Senha incorreta. Tente novamente.` e os conflitos de vínculo retornam os mesmos **409** de `/auth/google/link`. Sem conta correspondente → **401** `Conta Google não vinculada. Entre com e-mail e senha e vincule o Google no seu perfil.`. O vínculo (login ou `/auth/google/link`) exige e-mail Google verificado igual ao e-mail da conta; contas `BLOCKED`/`DELETED` não logam pelo Google. O CPF da conta é exposto no próprio perfil (`/auth/me`, login) e nas respostas administrativas (`UserResponseDTO` e export CSV), nunca em rotas públicas/internas. Migração `V3__signup_cpf_google.sql` adiciona `cpf`, `google_sub`, `google_email` e `google_linked_at` em `users`, com índices únicos parciais `cpf` (contas não `DELETED`) e `google_sub`. A purga LGPD remove a linha do usuário, cobrindo esses campos.

Regras detalhadas de status, roles, login Google e `tokenVersion` estão em [`regras-negocio.md`](../regras-negocio.md). O `users` valida `ver` (`tokenVersion`) e status em seus próprios endpoints; o gateway e os serviços de produto não consultam esse estado (ver [`gateway/README.md`](../gateway/README.md)).

## Usuários e empresas

- `GET /users` (ADMIN; página `page`, `size`, filtros `q`, `status`, `role`, ordenação), `GET /users/stats` (ADMIN), `GET /users/export` (ADMIN, CSV com coluna `cpf`), `GET /users/{id}` (ADMIN ou o próprio usuário). `UserResponseDTO` inclui `cpf` (contas legadas/admin sem CPF retornam nulo).
- `PUT /users/{id}` (ADMIN ou o próprio; `username`, `email`, `roles`), `PATCH /users/{id}/status` (ADMIN; `status`), `POST /users/{id}/roles` (ADMIN), `POST /users/{id}/resend-confirmation` (ADMIN), `DELETE /users/{id}` (ADMIN; soft delete).
- `GET /users/confirm/{id}` é **público** (confirmação de cadastro) e não devolve dados do usuário; a página estática `/user/confirm/{uuid}` chama esse endpoint.
- Empresas: `GET /users/companies` (ADMIN), `GET /users/companies/export` (ADMIN), `GET /users/companies/{id}` (ADMIN), `PUT /users/companies/{id}` (somente dono), `DELETE /users/companies/{id}` (ADMIN; soft delete da empresa e dos usuários dela).

## Funcionários / ajudantes / terceiros (`/workers`)

CRUD dos contatos de trabalho do próprio usuário autenticado (externo via gateway: `/users/workers`). Todas as operações são autenticadas e usam o id do usuário do token como dono (`user_id`), garantindo isolamento entre usuários.

| Método | Rota | Descrição |
| --- | --- | --- |
| `GET` | `/workers?page=0&size=10&name=&type=` | Listagem paginada (`PageResponse<WorkerResponseDTO>`). Filtros opcionais: `name` (contém, case-insensitive) e `type` (`FUNCIONARIO`, `AJUDANTE`, `TERCEIRO`, case-insensitive; em branco = sem filtro; inválido → **400**). Somente registros do usuário autenticado. |
| `POST` | `/workers` | Cria um worker do usuário autenticado (**200** `DefaultResponse<WorkerResponseDTO>` com `id`). Campos obrigatórios: `name`, `email` (válido), `phone`, `cpf`, `type`. |
| `GET` | `/workers/{id}` | Busca por id do usuário autenticado; inexistente ou de outro usuário → **404**. |
| `PUT` | `/workers/{id}` | Atualiza todos os 5 campos; inexistente ou de outro usuário → **404**. |
| `DELETE` | `/workers/{id}` | Soft delete (`status = DELETED`); inexistente ou de outro usuário é no-op (**200**). |

Regras:

- `WorkerType`: `FUNCIONARIO`, `AJUDANTE`, `TERCEIRO`. `WorkerResponseDTO` expõe apenas `id`, `name`, `email`, `phone`, `cpf` e `type` (status interno e `userId` não trafegam).
- CPF: normalizado (somente 11 dígitos) e validado pelos dígitos verificadores (rejeita tamanho diferente de 11, sequência repetida e dígitos inválidos); inválido → **400** `CPF inválido: informe 11 dígitos válidos`. Armazenado só com dígitos.
- CPF único por usuário entre workers não excluídos: create e update (excluindo o próprio id) → **409** `CPF já cadastrado`, reforçado pelo índice único parcial `(user_id, cpf) WHERE status <> 'DELETED'`.
- Exclusão é lógica (`@SQLDelete`/`@SQLRestriction`), mantendo histórico; leitura/edição por id são sempre filtradas por `user_id`; `DELETE` de registro de outro usuário não faz nada.
- LGPD: a purga do titular (`lgpd_purge_user`) cobre `workers` e faz hard delete por `user_id` antes de remover o usuário.

Migração: `V2__workers.sql` cria a tabela `workers` (PK uuid, timestamps, `name`, `email`, `phone`, `cpf varchar(11)`, `type varchar(20)`, `status varchar(20)`, `user_id uuid`, checks de `type`/`status`, índice em `user_id` e índice único parcial). Sem FK para `users` (mesmo padrão das outras tabelas de produto; evita problemas com soft delete/purga).

## Rotas internas (`/internal`)

Protegidas por `X-Internal-Token` (comparado a `internal.token`, segredo `INTERNAL_TOKEN`) e **bloqueadas no gateway** com 404:

- `GET /internal/profiles?ids=...` — perfis para o `fitness` e outros serviços.
- `GET /internal/profiles/by-role?role=...` — perfis ativos com a role (usado pelo diretório de profissionais do `fitness`).
- `GET /internal/profiles/by-email?email=...` — perfil por e-mail (convites de conta do `finances`).
- `GET /internal/sessions/{id}` — status e `tokenVersion` atuais do usuário (consulta do gateway para revogação de sessão; usuário inexistente/excluído → 404).

## Testes

```bash
mvn -pl users -am test
```

Cobrem autenticação por e-mail e CPF (formatos, credenciais inválidas, mensagens pt-BR), confirmação, vínculo de apps, roles/status, proteção administrativa, seeder (incluindo CPF), login Google por conta vinculada e não vinculada (`GOOGLE_LINK_REQUIRED` e vínculo durante o login), endpoints de vínculo/desvínculo, CPF obrigatório no cadastro (normalização, validação, duplicidade antes do e-mail existente e verificação do e-mail Google), regra de nova senha diferente da atual, rotas internas e workers (CPF, isolamento por usuário, soft delete e filtros); os testes usam H2/profile `test` sem Docker.
