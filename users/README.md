# Users

Serviço de identidade e contas da plataforma: cadastro/confirmação, login local ou Google, emissão/renovação de JWT, roles, vínculo de acesso a aplicativos, empresas e perfis internos consultados por outros serviços.

## Configuração

- Porta: `8181`; banco `users` (PostgreSQL, Flyway, `ddl-auto=validate`).
- Swagger: `/users/swagger-ui/index.html` (via gateway) / docs `/v3/api-docs` interno.
- RabbitMQ: publica na fila `default.notifications` (`EmailDTO`) para confirmação de cadastro, vínculo de app, reset de senha e reenvio.
- Variáveis principais: `SPRING_DATASOURCE_*`, `SPRING_RABBITMQ_*`, `API_SECURITY_TOKEN_SECRET` (igual ao gateway), `API_SECURITY_TOKEN_TTL_HOURS` (padrão `168`), `INTERNAL_TOKEN`, `GOOGLE_CLIENT_ID`, `SERVER_URL`, `APP_ACCESS_PATH`, `PASSWORD_RESET_PATH`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`.

## Autenticação (`/users/auth/...`)

| Método | Rota | Descrição |
| --- | --- | --- |
| `POST` | `/auth/register` | Cadastro (`email`, `username`, `password`, `role`, `companyID`). Sempre responde **202** com mensagem genérica; cria `WAITING_CONFIRMATION` e envia e-mail de confirmação. E-mail existente não cria conta nem envia e-mail. |
| `POST` | `/auth/login` | Login (`email`, `password`, `tokenGmail`, `app`, `role`). Retorna `LoginResponseDTO` (`id`, `username`, `email`, `lastLogin`, `token`, `roles`, `apps`). Se a conta ainda não tem a role do app, envia link de vínculo e responde **202 sem token**. **401** = credenciais/token inválidos; **403** = conta inativa, app `ADMIN` ou role incompatível. |
| `GET` | `/auth/me` | Autenticado. Retorna o usuário e um **token renovado** (expiração deslizante) para o mesmo `aud` do token atual. |
| `PUT` | `/auth/password` | Autenticado. Troca de senha (`currentPassword`, `newPassword` ≥ 8 e diferente); senha atual errada → **400**. Incrementa `tokenVersion` e devolve token novo. |
| `POST` | `/auth/password/forgot` | Inicia reset por e-mail; responde **202** genérico. Token de ação válido por 30 min, uso único. |
| `POST` | `/auth/password/reset` | Redefine a senha com `token` + `newPassword`; incrementa `tokenVersion`. |
| `POST` | `/auth/apps/request` | Solicita vínculo de acesso a outro app (`email`, `app`, `role` opcional); responde **202** genérico. |
| `POST` | `/auth/apps/confirm` | Confirma o vínculo com o token enviado por e-mail. |
| `POST` | `/auth/logout-all` | Autenticado. Invalida sessões incrementando `tokenVersion`. |

Regras detalhadas de status, roles, login Google e `tokenVersion` estão em [`regras-negocio.md`](../regras-negocio.md). O `users` valida `ver` (`tokenVersion`) e status em seus próprios endpoints; o gateway e os serviços de produto não consultam esse estado (ver [`gateway/README.md`](../gateway/README.md)).

## Usuários e empresas

- `GET /users` (ADMIN; página `page`, `size`, filtros `q`, `status`, `role`, ordenação), `GET /users/stats` (ADMIN), `GET /users/export` (ADMIN, CSV), `GET /users/{id}` (ADMIN ou o próprio usuário).
- `PUT /users/{id}` (ADMIN ou o próprio; `username`, `email`, `roles`), `PATCH /users/{id}/status` (ADMIN; `status`), `POST /users/{id}/roles` (ADMIN), `POST /users/{id}/resend-confirmation` (ADMIN), `DELETE /users/{id}` (ADMIN; soft delete).
- `GET /users/confirm/{id}` é **público** (confirmação de cadastro) e não devolve dados do usuário; a página estática `/user/confirm/{uuid}` chama esse endpoint.
- Empresas: `GET /users/companies` (ADMIN), `GET /users/companies/export` (ADMIN), `GET /users/companies/{id}` (ADMIN), `PUT /users/companies/{id}` (somente dono), `DELETE /users/companies/{id}` (ADMIN; soft delete da empresa e dos usuários dela).

## Rotas internas (`/internal`)

Protegidas por `X-Internal-Token` (comparado a `internal.token`, segredo `INTERNAL_TOKEN`) e **bloqueadas no gateway** com 404:

- `GET /internal/profiles?ids=...` — perfis para o `fitness` e outros serviços.
- `GET /internal/profiles/by-role?role=...` — perfis ativos com a role (usado pelo diretório de profissionais do `fitness`).
- `GET /internal/profiles/by-email?email=...` — perfil por e-mail (convites de conta do `finances`).

## Testes

```bash
mvn -pl users -am test
```

Cobrem autenticação, confirmação, vínculo de apps, roles/status, proteção administrativa, seeder e rotas internas; os testes usam H2/profile `test` sem Docker.
