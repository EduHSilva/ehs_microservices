# Plataforma EHS — backend em microservices

Backend da plataforma EHS Solutions, composto por serviços independentes em **Java 25 / Spring Boot 4.2.0** (e Kotlin no `study`), um serviço em **Go 1.26** (`fitness`), descoberta com **Eureka**, mensageria com **RabbitMQ**, persistência em **PostgreSQL** e entrada pública via **nginx** + **certbot**.

As regras de negócio transversais estão em [`regras-negocio.md`](regras-negocio.md). Cada serviço documenta contratos, configuração e limitações no próprio README.

## Arquitetura

```
navegador / apps
      │
      ▼
   nginx (80/443) ── landing, páginas de conta e UIs /app/*
      │
      ▼
 gateway (8080) ── valida JWT, aud/role, injeta X-User-ID / X-User-Roles / X-App-Scope
      │
      ├── users (8181)          autenticação, roles, empresas, funcionários/ajudantes/terceiros, perfis internos
      ├── budgets (8383)        clientes, orçamentos, kanban
      ├── shops (9292)          listas de compras, preços e integração com Finanças
      ├── finances (8989)       contas, transações, metas, cartões, compartilhamento
      ├── assistant (8787)      chat SSE somente leitura do Finanças (somente ADMIN)
      ├── tasks (8686)          tarefas/lembretes compartilhados (Study + Orçamentos)
      ├── study (9191)          notas, projetos, foco, flashcards SRS, ABNT, simulado
      ├── notifications (8484)  consumo de fila e envio de e-mails
      ├── fitness (9090, Go)    treinos, dieta, planos e vínculo aluno/profissional
      └── payments (8282)       links Stripe Connect (destination charge), taxa embutida, assinaturas e webhooks

service-discover (8761) <── registro Eureka de todos os serviços
admin (9091)            <── Spring Boot Admin sobre o registro Eureka
PostgreSQL 17 (dev 5433) / RabbitMQ 4 (5672, painel 15672)
Integrações externas: Groq (assistant/study), SMTP Gmail (notifications), API de exercícios (fitness), Stripe (payments)
```

O `gateway` expõe cada serviço pelo prefixo do nome (`/users/**`, `/budgets/**`, `/shops/**`, `/finances/**`, `/assistant/**`, `/tasks/**`, `/study/**`, `/fitness/**`, `/notifications/**`, `/payments/**`) e remove o prefixo antes de encaminhar. Também existem aliases explícitos:

- `/health/**` → raiz do `fitness` (mesmas rotas de `/fitness/**`, sem o prefixo).
- `/admin/**` → painel Spring Boot Admin (em produção o nginx devolve 404; acesso por túnel SSH).

## Serviços

| Módulo | Porta | Banco | Tecnologia | Responsabilidade |
| --- | --- | --- | --- | --- |
| [`common`](common/README.md) | — | — | Java | Contratos e utilitários compartilhados (não é deployável) |
| [`service-discover`](service-discover/README.md) | 8761 | — | Java / Eureka | Registro e descoberta de serviços |
| [`admin`](admin/README.md) | 9091 | — | Java / Spring Boot Admin | Painel de monitoramento das instâncias registradas |
| [`gateway`](gateway/README.md) | 8080 | — | Java / Spring Cloud Gateway | Roteamento, autenticação JWT, escopo por app e CORS |
| [`users`](users/README.md) | 8181 | `users` | Java | Cadastro/login, JWT, roles, empresas, funcionários/ajudantes/terceiros, links de acesso e perfis internos |
| [`payments`](payments/README.md) | 8282 | `payments` | Java | Links Stripe Connect (destination charge para o prestador) com taxa embutida, assinaturas, entitlements, webhooks e callback interno de status para o `budgets` |
| [`budgets`](budgets/README.md) | 8383 | `budgets` | Java | Clientes, orçamentos, itens, aprovação pública, kanban, cobrança por link e integração de pagamentos recebidos com o Finanças (plano pago) |
| [`shops`](shops/README.md) | 9292 | `shops` | Java | Produtos, lista pendente, compras concluídas, histórico de preços e sincronização de cada lista como despesa no Finanças |
| [`notifications`](notifications/README.md) | 8484 | `notifications` | Java | Consumo da fila de e-mail, templates i18n, SMTP e histórico |
| [`finances`](finances/README.md) | 8989 | `finances` | Java | Contas PF/PJ, compartilhamento, transações, importação, recorrências, cartões, metas, projeções e rotas internas para o `budgets`/assistant |
| [`assistant`](assistant/README.md) | 8787 | — | Java | Chat SSE somente leitura do Finanças via Groq (somente ADMIN) |
| [`tasks`](tasks/README.md) | 8686 | `tasks` | Java | Tarefas e recorrências do Study e lembretes do Orçamentos |
| [`study`](study/README.md) | 9191 | `study` | Kotlin | Notas, pastas, projetos, foco, flashcards SRS, revisão ABNT e simulado |
| [`fitness`](fitness/README.md) | 9090 | `health` | Go (módulo `health`) | Treinos, dieta, agenda, planos e vínculo aluno/profissional |

Os bancos são criados por [`init.sql`](init.sql) em volumes novos. O schema é versionado pelo Flyway nos serviços Java/Kotlin e por migrações no boot do `fitness` (`ddl-auto=validate` nos serviços Spring).

## URLs locais (docker compose)

- nginx / landing: `http://localhost`
- gateway: `http://localhost:8080`
- Eureka: `http://localhost:8761`
- Spring Boot Admin (dev, via nginx ou gateway): `http://localhost/admin/`
- RabbitMQ management (dev): `http://localhost:15672` (prefixo `/rabbitmq` via nginx)
- PostgreSQL: `localhost:5433` (usuário/senha padrão de dev: `postgres`/`postgres`)
- Swagger/OpenAPI (público via gateway): `/users/swagger-ui/index.html`, `/budgets/swagger-ui/index.html`, `/shops/swagger-ui/index.html`, `/finances/swagger-ui/index.html`, `/tasks/swagger-ui/index.html`, `/study/swagger-ui/index.html`; no `fitness`: `/fitness/swagger/index.html`.
- Webhooks públicos do Stripe (via gateway): `POST /payments/webhooks/stripe` (assinaturas e links de orçamento) e `POST /payments/webhooks/stripe/connect` (eventos de conta conectada e pagamentos via Connect).
- Geração de link de pagamento do orçamento (autenticada): `POST /budgets/budgets/{id}/payment-link`; onboarding/status Stripe Connect do prestador (autenticados): `GET /payments/connect/account`, `POST /payments/connect/onboarding`, `POST /payments/connect/dashboard`.
- Configuração da integração com o Finanças (autenticada): orçamentos no plano pago `GET/PUT /budgets/finance-settings` e reprocessamento `POST /budgets/budgets/{id}/finance-sync/retry`; Compras `GET/PUT /shops/finance-settings` e reprocessamento `POST /shops/purchase-lists/{id}/finance-sync/retry`.

## Pré-requisitos

- Docker + Docker Compose.
- JDK 25+ para compilar/testar os módulos Java (o projeto tem target **25**; JDK 27 também compila). Configure o Project SDK e o Maven Runner do IntelliJ com um desses JDKs — não é necessário JDK 26.
- Go 1.26+ apenas para desenvolver/testar o `fitness` fora do Docker.
- Opcionais: chave da Groq (`GROQ_API_KEY`) para `assistant`/simulado do `study`; credenciais SMTP Gmail para envio real de e-mails; API de exercícios para o `fitness`; chaves do Stripe (`STRIPE_SECRET_KEY`/`STRIPE_WEBHOOK_SECRET`) para cobrança por link e assinaturas (sem elas o `payments` sobe e os endpoints de pagamento respondem 503); `STRIPE_CONNECT_WEBHOOK_SECRET` e `PAYMENTS_CONNECT_*` para Connect (sem o segredo Connect o webhook de conta conectada responde 503; taxas padrão `3.99`% + `39` centavos); `FINANCES_SERVICE_URL` para o `budgets`/`shops` integrarem com o Finanças (`http://localhost:8989` local; `http://finances:8989` no compose) e `BUDGETS_ENTITLEMENTS_*` para ajustar timeout/cache do plano.

## Rodando localmente

1. Copie `.env.example` para `.env` e ajuste os valores locais (o `.env` é ignorado pelo Git; nunca versione segredos).
2. Suba a stack:

```bash
docker compose up -d --build
```

ou `./build-and-up.sh` (executa `docker compose up --build`).

Se existir um `docker-compose.override.yml` local (não versionado), o Compose o carrega automaticamente — é usado, por exemplo, para limitar memória/JVM em desenvolvimento.

## Build e testes

Testes Java/Kotlin (usam mocks/H2 quando aplicável). O `budgets` possui um teste de
integração com PostgreSQL real via Testcontainers, que exige Docker e é ignorado
automaticamente quando o Docker não está disponível:

```bash
# todos os módulos
mvn clean verify

# apenas um módulo e suas dependências (ex.: gateway)
mvn -pl gateway -am test

# limpar antes se houver classes antigas em target/classes (testes de cobertura LGPD)
mvn clean test
```

Testes do `fitness`:

```bash
cd fitness
go test ./...
```

No IntelliJ, selecione o JDK 25+ como SDK do projeto e do Maven e rode os testes/coverage normalmente. O `pom.xml` raiz define `java.version=25`, Spring Boot `4.2.0` e Spring Cloud `2026.0.0`.

## CI e imagens Docker

[`.github/workflows/build.yml`](.github/workflows/build.yml):

- `test-java`: `mvn clean verify` em Java 25.
- `test-go`: `go test ./...` no `fitness` (Go 1.26.5).
- Em `main`, tags `v*` e execução manual: build e push no GHCR das imagens Java dos 12 serviços deployáveis (`Dockerfile` multi-stage com builder Maven/Temurin 25 e runtime Temurin 25 JRE) e da imagem do `fitness` (`linux/amd64`).

## Produção

- [`docker-compose.prod.yml`](docker-compose.prod.yml) usa imagens do GHCR (`GHCR_IMAGE_PREFIX` e `IMAGE_TAG`), expõe apenas nginx/certbot ao público e liga Admin/RabbitMQ e serviços internos sem publicar portas no host.
- O nginx de produção (`infra/nginx/prod/`) bloqueia `/admin`, `/rabbitmq`, `/actuator` e `/*/actuator` com 404; o acesso ao Spring Boot Admin e ao RabbitMQ é feito por túnel SSH (portas em `127.0.0.1`). Veja [`admin/README.md`](admin/README.md).
- O nginx serve a landing em `/`, as páginas de conta em `/user/reset-password`, `/user/confirm/{uuid}` e `/user/app-access`, a política de privacidade em `/app/privacidade/` e as UIs dos produtos em `/app/*/`.
- `scripts/deploy.sh` atualiza stacks remotas (`git pull --ff-only`, `docker compose pull`, `up -d --force-recreate --wait`); na stack de microservices o `IMAGE_TAG` é fixado no commit puxado (`:<sha>` do GHCR) e o deploy falha se algum container não ficar healthy. `scripts/init-letsencrypt.sh` emite os certificados iniciais. O backup obrigatório e o procedimento de rollback estão em [`scripts/DEPLOY_ROLLBACK.md`](scripts/DEPLOY_ROLLBACK.md).
- Variáveis obrigatórias em produção estão descritas em `.env.example`: `POSTGRES_PASSWORD`, `RABBITMQ_DEFAULT_USER/PASS`, `GHCR_IMAGE_PREFIX`, `SERVER_URL`, `API_SECURITY_TOKEN_SECRET`, `INTERNAL_TOKEN`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `ADMIN_CPF`, `ADMIN_MONITOR_PASSWORD` (login do Spring Boot Admin). Para pagamentos: `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`, `PAYMENTS_SERVICE_URL`, `BUDGETS_SERVICE_URL`, `FINANCES_SERVICE_URL` e, opcionalmente, `BUDGETS_APPROVAL_PATH`/`STRIPE_API_BASE`, além de `STRIPE_CONNECT_WEBHOOK_SECRET` e `PAYMENTS_CONNECT_*` para recebimentos diretos/Connect. Cadastre dois webhooks públicos no Stripe: `https://<domínio>/payments/webhooks/stripe` (assinaturas e links de orçamento) e `https://<domínio>/payments/webhooks/stripe/connect` (eventos Connect, com segredo próprio). Cada prestador precisa concluir o onboarding Stripe Connect em Configurações > Pagamentos antes de gerar links.

## Exclusão de dados (LGPD)

A purga completa por titular é manual e documentada em [`scripts/purge-user/README.md`](scripts/purge-user/README.md). Ela usa as funções `lgpd_purge_user` instaladas no boot de cada serviço e cobre todos os bancos de dados de usuário.

## Autenticação e escopo

Resumo: o login (`POST /users/auth/login`) recebe `app` (`ADMIN`, `BUDGETS`, `SHOPS`, `FINANCES`, `STUDY`, `FITNESS`) e `role` opcional; o JWT resultante carrega `sub`, `aud`, `roles`, `iss=auth` e `ver` (`tokenVersion`). O gateway valida assinatura/expiração/emissor e injeta `X-User-ID`, `X-User-Roles` e, para `tasks`/`assistant`, `X-App-Scope`; exige `aud` e role compatíveis nos serviços com `AppScope` (`budgets`, `shops`, `finances`, `study`, `fitness`) — `users` é exceção (o próprio serviço valida roles/admin), `tasks` segue o escopo compartilhado e o `assistant` exige token `FINANCES` de usuário `ADMIN`. Rotas `/internal/**` nunca são expostas pelo gateway; as únicas rotas públicas do `payments` são os webhooks do Stripe (`/payments/webhooks/stripe` e `/payments/webhooks/stripe/connect`). No fluxo de pagamento, o `budgets` orquestra: chama o `payments` por rota interna autenticada por `X-Internal-Token`, e o `payments` devolve a atualização de status ao `budgets` pelo mesmo segredo; após o pagamento, o `budgets` cria a receita no Finanças via `/internal/finance/transactions/income` (também com `X-Internal-Token`) quando a integração está ativa no plano pago; o `shops` cria/atualiza/exclui a despesa de cada lista via `/internal/finance/transactions/expense` (e lista contas/categorias de saída em `/internal/finance/**`) conforme a configuração do usuário. Detalhes e limitações (como a janela de revogação de JWT fora do `users`) estão em [`regras-negocio.md`](regras-negocio.md) e [`gateway/README.md`](gateway/README.md).

## Documentação relacionada

- [`regras-negocio.md`](regras-negocio.md) — regras transversais de contas, roles, isolamento, links e marca.
- [`scripts/purge-user/README.md`](scripts/purge-user/README.md) — runbook LGPD.
- READMEs de cada módulo listados na tabela acima.
