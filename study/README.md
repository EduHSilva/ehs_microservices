# Study

Serviço do produto EHS Estudos, escrito em **Kotlin 2.3.21 / Spring Boot 4.2.0**. Cobre dashboard semanal, foco, notas/pastas, projetos com etapas/versões e progresso integrado ao `tasks`, flashcards com repetição espaçada (SRS), revisão ABNT de documentos e geração de simulado com IA.

## Configuração

- Porta: `9191`; banco `study` (PostgreSQL, Flyway `V1__init.sql` + `V2__flashcards.sql` + `V3__flashcard_audio.sql` + `V4__simulation_storage.sql` + `V5__study_credits.sql`, `ddl-auto=validate`); registrado no Eureka.
- Swagger: `/study/swagger-ui/index.html` (via gateway) / docs `/v3/api-docs`.
- Arquivo de configuração: `src/main/resources/application.yaml`.
- Variáveis: `SPRING_DATASOURCE_*` (compose), `TASKS_SERVICE_URL` (padrão `http://localhost:8686`), `PAYMENTS_SERVICE_URL` (padrão `http://localhost:8282`; no compose `http://payments:8282`), `INTERNAL_TOKEN` (segredo compartilhado das rotas `/internal`), `STUDY_FREE_REVIEW_LIMIT` (padrão `1`), `STUDY_FREE_SIMULATION_LIMIT` (padrão `1`), `STUDY_CREDIT_PRICE_CENTS` (padrão `500`), `STUDY_CREDITS_TIME_ZONE` (padrão `America/Sao_Paulo`), `GROQ_API_KEY`, `GROQ_BASE_URL` (padrão `https://api.groq.com/openai/v1`), `ASSISTANT_MODEL` (padrão `openai/gpt-oss-120b`), `ASSISTANT_FALLBACK_MODEL`, `SERVER_URL` (Swagger no Eureka), `REVIEW_MAX_FILE_SIZE` (padrão `20MB`), `REVIEW_MAX_REQUEST_SIZE` (padrão `25MB`), `FLASHCARD_AUDIO_MAX_SIZE_BYTES` (padrão `52428800`, 50 MB).
- Identidade: `X-User-ID` injetado pelo gateway; fuso do cliente via `X-Time-Zone`/`RequestTimeZone` (usado em dashboard e vencimento de flashcards). Todas as queries são filtradas pelo usuário do token.

## Endpoints (prefixo externo `/study`)

### Dashboard e foco

- `GET /study/dashboard` — progresso semanal (segunda a domingo no fuso do request), busca tarefas no `tasks` (`GET /?page=0&size=1000` com janela da semana, headers `X-User-ID` e `X-Time-Zone`; falha degrada para lista vazia), até 10 tarefas e 5 notas recentes; dias `DAILY` contam cada dia agendado no intervalo.
- `GET /study/focus?date=YYYY-MM-DD&page=0&size=10` — sessões de foco do dia (ordenadas por conclusão); `GET /study/focus/{id}`; `POST /study/focus` (`minutes`, `title`); `PUT /study/focus/{id}`. Não há endpoint de exclusão.

### Notas e pastas

- Pastas: `GET/POST /study/notes/folders`, `GET/PUT/DELETE /study/notes/folders/{id}` (nome obrigatório; soft delete).
- Notas: `GET /study/notes` (paginado), `GET /study/notes/{id}`, `POST /study/notes/{folderId}` (cria nota na pasta do usuário; `title`, `content`, `folderId`), `PUT /study/notes/{id}` (`folderId` opcional move a nota), `DELETE /study/notes/{id}`.

### Projetos, etapas e versões

- `GET/POST /study/projects`, `GET/PUT/DELETE /study/projects/{id}` — `id` opcional, `title`, `status` (`WAITING`, `WORKING`, `DONE`; padrão `WAITING`), `advisor`, `link` normalizado/limitado; listagem ordena `WAITING → WORKING → DONE` e depois título (case-insensitive). Resposta inclui etapas e versões, status, progresso, orientador e link.
- `POST /study/project/stage` (`idProject`, `title`, `done`), `POST /study/project/stage/bulk` (`idProject`, `titles`), `PUT /study/project/stage/{id}`.
- `POST /study/project/version` (`idProject`, `title`, `dueDate`), `PUT /study/project/version/{id}`.
- Progresso (`ProjectProgress.percent`): `(etapas concluídas + tarefas DONE não DELETED) / (total de etapas + tarefas ativas) * 100`. As tarefas vêm do `tasks` em janela de 2 anos ao redor de hoje; se o `tasks` falhar, usa apenas etapas.

### Flashcards (SRS)

- `GET/POST /study/flashcards/decks`, `GET/PUT/DELETE /study/flashcards/decks/{id}` (listagem paginada padrão `page=0,size=50`; resposta de deck inclui `dueCount` e lista de cards vazia).
- `GET /study/flashcards/decks/{deckId}/cards` (padrão `0/200`), `POST /study/flashcards/decks/{deckId}/cards` (`front`/`back` obrigatórios; `dueDate` opcional padrão agora; `interval=0`, `ease=2.5`, `repetitions=0`), `PUT /study/flashcards/cards/{id}`, `DELETE /study/flashcards/cards/{id}`.
- `GET /study/flashcards/due?until=ISO&page=0&size=200` — cards vencidos até `until` (padrão agora), ordenados por `dueDate` e criação.
- `POST /study/flashcards/cards/{id}/review` — corpo `{ "quality": "..." }` (normalizado trim/lowercase):
  - `"again"`, `"wrong"` ou `"errei"`: `repetitions=0`, `interval=1`, `ease=max(1.3, ease-0.2)`, vencimento +1 dia.
  - `"good"`, `"ok"` ou `"acertei"`: `repetitions++`; `interval=1` se primeira repetição, `3` na segunda, depois `max(1, round(interval*ease))`; `ease=max(1.3, ease+0.05)`; vencimento soma `interval` dias.
  - Outro valor → **400** `"Review quality must be 'again' or 'good'"`.
  - Datas calculadas no início do dia (`RequestTimeZone`).

#### Áudio dos flashcards (metadados)

O áudio é referenciado por metadados de um arquivo já existente no Google Drive do usuário; o `study` não recebe bytes, não faz upload nem guarda tokens de terceiros. Cada card tem no máximo um áudio (tabela `flashcard_audios`, 1:1 com `flashcards`, `ON DELETE CASCADE`; apagar card/áudio remove só a referência, nunca o arquivo no Drive).

- Contrato JSON (camelCase, igual aos demais DTOs do módulo). Em `POST /study/flashcards/decks/{deckId}/cards` e `PUT /study/flashcards/cards/{id}`, o campo `audio` é opcional:
  ```json
  "audio": {
    "provider": "GOOGLE_DRIVE",
    "fileId": "id-do-arquivo-no-drive",
    "name": "aula.mp3",
    "mimeType": "audio/mpeg",
    "sizeBytes": 2048
  }
  ```
- Respostas que retornam cards (`GET .../cards`, `GET /study/flashcards/due`, `POST`/`PUT` e `review`) incluem `audio` com os mesmos campos, ou `null` quando o card não tem áudio.
- Semântica de atualização: `PUT` sem `audio` (campo omitido ou `null`) **preserva** o áudio existente; `PUT` com `audio` **substitui** os metadados; envio do mesmo `audio` é idempotente. A remoção é explícita em `DELETE /study/flashcards/cards/{id}/audio` (resposta `DefaultResponse` com `data: null`; 404 se o card/áudio não for do usuário).
- Validação (violação → **400** via `InvalidRequestException`; card/áudio de outro usuário → **404** via `findByIdAndUserId`):
  - `provider`: normalizado `trim`/uppercase; apenas `GOOGLE_DRIVE`.
  - `fileId` e `name`: obrigatórios, não vazios após `trim`, até 255 caracteres.
  - `mimeType`: normalizado para minúsculas (parâmetros após `;` ignorados); whitelist somente áudio: `audio/mpeg`, `audio/mp3`, `audio/mp4`, `audio/m4a`, `audio/x-m4a`, `audio/ogg`, `audio/wav`, `audio/x-wav`, `audio/webm`, `audio/aac`, `audio/flac`, `audio/x-flac`.
  - `sizeBytes`: inteiro > 0 e ≤ `FLASHCARD_AUDIO_MAX_SIZE_BYTES` (propriedade `study.flashcard-audio.max-size-bytes`; padrão `52428800` bytes = 50 MB).
- LGPD: `db/lgpd_purge.sql` apaga também `flashcard_audios`, `simulation_attempts`, `simulations`, `study_monthly_usage`, `study_credit_accounts` e `study_credit_ledger` do usuário (apenas metadados de áudio; arquivos externos não são tocados).

### Revisão ABNT e extração de documentos

- `POST /study/review/analyze` — multipart com `file` obrigatório (PDF, DOCX, TXT/MD; `.doc` legado rejeitado; limite 20 MB no serviço). Consome a cota mensal gratuita de revisão ABNT (ou 1 crédito avulso; ver "Cotas e créditos").
- `POST /study/review/analyze-url` — JSON `{ "url": "..." }`; consome a mesma cota mensal de revisão ABNT (compartilhada com `/analyze`). aceita apenas `http/https`, até 3 redirecionamentos, normaliza Google Docs para export DOCX, bloqueia SSRF (localhost, `.local`, loopback/private/link-local/site-local/multicast, `0/8`, CGNAT `100.64-127`, ULA `fc00::/7`, IPv4 mapeado em IPv6), valida content-type (PDF/Word/DOCX/HTML/texto) e remove HTML; timeouts de conexão 10s/requisição 30s. A conexão usa diretamente o IP resolvido e validado (host pinning), sem nova resolução DNS; em HTTPS o SNI e a validação de hostname continuam usando o domínio original.
- `AbntAnalyzer` faz 13 verificações determinísticas (título 5..200 caracteres, presença de INTRODUÇÃO, OBJETIVO, CONCLUSÃO/CONSIDERAÇÕES FINAIS, RESUMO, REFERÊNCIAS, citações com ano, referências com ano, ordem alfabética, seções numeradas, parágrafos, primeira pessoa até 5 ocorrências, mínimo de 200 palavras) e devolve título, arquivo, contagens, trecho (900 caracteres), checks com status/dica, referências (até 40, valida ano e tamanho ≥ 25) e sugestões. Não persiste o documento nem faz detecção de plágio.

### Simulado com IA

- `POST /study/simulations/generate` — JSON `{ "folderIds": [...], "noteIds": [...], "questionCount": 5, "difficulty": "medium" }`. Resolve a união das notas do usuário (pastas e/ou ids), exige conteúdo não vazio, limita o contexto a 12.000 caracteres, `questionCount` para 1..20, dificuldade `easy`/`fácil`, `hard`/`difícil` (demais → `medium`).
- Prompt em pt-BR (respeita o idioma da nota) pedindo exatamente N questões com 4 alternativas, `correctIndex` 0..3, explicação e título da nota; Groq com timeout conectar 10s/leitura 60s, `max_completion_tokens=1800`, temperatura 0.4 e fallback de modelo em 429/5xx. Resposta é limpa (fences/JSON extraído), validada (pelo menos uma questão; alternativas ≥ 2 com remapeamento de `correctIndex`); inválida → **400** `"AI returned an invalid quiz format"`. O simulado gerado é persistido (tabelas `simulations` e `simulation_attempts`) e a resposta inclui `id`, `difficulty` e `createdAt`.
- `GET /study/simulations?page=0&size=20` — histórico do usuário (mais recentes primeiro; `page` mínimo 0 e `size` limitado a 1..100), com `attemptsCount`, `bestCorrect`, `lastCorrect` e `lastAttemptAt` de cada simulado.
- `GET /study/simulations/{id}` — detalhe com questões e tentativas ordenadas da mais recente para a mais antiga. Simulado de outro usuário ou inexistente → **404**.
- `POST /study/simulations/{id}/attempts` — JSON `{ "answers": [1, null, ...] }` com índices 0-based (nulo = em branco). Valida quantidade (não pode exceder o total de questões) e índice dentro das alternativas; completa respostas faltantes com nulo e calcula `correct`/`total` no servidor. Resposta traz a tentativa com `answers` normalizado.
- `DELETE /study/simulations/{id}` — remove o simulado e suas tentativas (cascade), somente do próprio usuário.

### Cotas e créditos (Estudos)

O `STUDY` não tem assinatura recorrente no catálogo do `payments`: cada usuário tem cota mensal gratuita por recurso e pode comprar créditos avulsos de **R$ 5,00** (`500` centavos, BRL), compartilhados entre revisão ABNT e simulado, sem expiração.

- **Cotas mensais gratuitas** (padrão `1` revisão ABNT + `1` simulado por mês): contadas por `user_id` + recurso + mês `YYYY-MM` no fuso `STUDY_CREDITS_TIME_ZONE` (padrão `America/Sao_Paulo`); o mês vira no dia 1 às 00:00 desse fuso (não há reset manual). Tabela `study_monthly_usage`.
- **Créditos avulsos** (tabela `study_credit_accounts` com saldo + `study_credit_ledger` com lançamentos `PURCHASE`/`CONSUME`): quando a cota mensal do recurso acabou, a ação consome **1 crédito** do saldo; o mesmo saldo vale para ABNT e simulado. Crédito não expira.
- **Cobrança só em sucesso**: a cota/crédito é reservada antes de executar a ação e devolvida se a ação falhar (extração/ABNT/Groq/validação). Falha não incrementa cota nem debita crédito; bloqueio por limite acontece **antes** de chamar a extração ou o Groq. A reserva usa lock pessimista por usuário/recurso/mês (e por conta de créditos) e retry único em violação de unicidade; testes cobrem concorrência básica (duas requisições simultâneas não passam do limite nem deixam saldo negativo).
- **ADMIN** (`X-User-Roles` com `ADMIN`) ignora limites e créditos e não consome cota nem crédito.
- **Bloqueio**: sem cota e sem crédito, `POST /study/review/analyze`, `/analyze-url` ou `POST /study/simulations/generate` respondem **402** com o mesmo contrato do `finances` (JSON cru, sem envelope `DefaultResponse`):
  ```json
  {
    "code": "PLAN_LIMIT_EXCEEDED",
    "feature": "abntReview",
    "limit": 1,
    "current": 1,
    "message": "Limite gratuito mensal de 1 revisão(ões) ABNT atingido. Compre um crédito avulso para continuar."
  }
  ```
  Features: `abntReview` (revisão ABNT) e `simulation` (simulado). `current` é o uso mensal atual (`limit` quando bloqueado por cota; poderá ser `null` se não houver contagem aplicável).
- `GET /study/credits` — resumo de cotas/saldo do usuário autenticado (`X-User-ID`, nunca `userId` de query/corpo). Resposta `200` (`DefaultResponse`):
  ```json
  {
    "message": "Credits retrieved successfully",
    "data": {
      "month": "2026-12",
      "timeZone": "America/Sao_Paulo",
      "admin": false,
      "features": {
        "abntReview": { "used": 1, "limit": 1 },
        "simulation": { "used": 0, "limit": 1 }
      },
      "creditsBalance": 2,
      "creditPriceCents": 500
    }
  }
  ```
  Para `ADMIN`, `admin` é `true` e o uso exibido é o contabilizado (o admin não consome).
- `POST /study/credits/purchase` — corpo opcional `{ "returnUrl": "https://..." }` (`http/https`, até 2048 caracteres; `userId` no corpo é ignorado). Chama o `payments` (`POST /internal/study/credit-purchases` com `X-Internal-Token`) para criar/reaproveitar um link de pagamento Stripe de R$ 5,00. Resposta `200` (`DefaultResponse`):
  ```json
  {
    "message": "Credit purchase created successfully",
    "data": {
      "paymentId": "uuid-da-compra-no-payments",
      "url": "https://checkout.stripe.com/...",
      "amountCents": 500,
      "currency": "BRL",
      "status": "PENDING"
    }
  }
  ```
  Erros: `payments` indisponível/sem `INTERNAL_TOKEN` configurado no `study` ou `payments` sem Stripe configurado → **503** (`{"message":"Serviço de pagamentos indisponível", ...}`); falha do Stripe ao criar o link → **502** (`{"message":"Falha ao criar cobrança no provedor de pagamentos", ...}`); nunca 402. A URL de pagamento não é logada.
- **Confirmação interna** (chamada pelo `payments` após o webhook pago): `POST /internal/study/credits/confirm` com `X-Internal-Token` (tempo constante; ausente/errado → **403**; rota não exposta no gateway). Corpo `{ "purchaseId": uuid, "userId": uuid, "amountCents": 500, "currency": "BRL", "paidAt": "ISO-8601?" }`; valida valor igual a `STUDY_CREDIT_PRICE_CENTS` e moeda `BRL` (divergência → **400**), credita 1 crédito de forma **idempotente por `purchaseId`** (`uk_study_credit_ledger_purchase`): reenvio devolve `credited: false` com o saldo atual; mesmo `purchaseId` para outro usuário → **409**. Resposta `200` crua: `{ "purchaseId": "...", "credited": true, "creditsBalance": 1 }`. Não há polling dedicado: o frontend consulta `GET /study/credits` após o retorno do checkout.

## Limitações conhecidas

- Ausência de rate limit nos endpoints de revisão/simulado.
- Cotas/créditos: compra de crédito só pelo fluxo web (sem checkout nativo no app); a confirmação depende do webhook do Stripe e do callback `payments -> study` (se o `study` estiver fora no momento, o webhook devolve 500 e o Stripe reenvia; o crédito é idempotente).
- `Focus` sem delete.
- Áudio dos flashcards guarda apenas metadados de referência ao Drive: não há upload, storage nem proxy de bytes no backend (o player busca o arquivo direto no Drive do usuário).
- Sem `GROQ_API_KEY`, o simulado responde erro amigável.

## Testes

```bash
mvn -pl study -am test
```

Testes cobrem SRS, dashboard/progresso, controllers (standalone), extração/ABNT e slices JPA para persistência/LGPD; apenas o smoke test de contexto sobe a aplicação completa.
