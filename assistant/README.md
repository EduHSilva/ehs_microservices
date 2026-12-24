# Assistant

Serviço do **assistente financeiro** do EHS Finanças: responde em streaming (SSE) perguntas somente leitura sobre os dados do usuário, consultando o `finances` por endpoints internos e usando a API da Groq (compatível com OpenAI). Hoje o acesso é restrito a usuários com role `ADMIN`.

## Configuração

- Porta: `8787`; sem banco de dados; registrado no Eureka (`EUREKA_URL`, `EUREKA_REGISTER`, `EUREKA_FETCH`).
- Propriedades/variáveis:
  - Groq: `GROQ_API_KEY` (vazio → `503`), `GROQ_BASE_URL` (padrão `https://api.groq.com/openai/v1`), `ASSISTANT_MODEL` (padrão `openai/gpt-oss-120b`), `ASSISTANT_FALLBACK_MODEL` (padrão `openai/gpt-oss-20b`), `ASSISTANT_MAX_OUTPUT_TOKENS` (padrão `1200`).
  - Finanças: `FINANCES_SERVICE_URL` (padrão `http://localhost:8989`), `INTERNAL_TOKEN` (enviado como `X-Internal-Token`).
  - Quota: `ASSISTANT_QUOTA_USER` (padrão `60`/dia), `ASSISTANT_QUOTA_GLOBAL` (padrão `300`/dia), em memória por dia UTC (zera no deploy).
  - Async/SSE: timeout de request `240s`; actuator expõe `health,info` (probes habilitados).

## Endpoint

`POST /assistant/chat` (externo via gateway `/assistant/chat`) — produz `text/event-stream` com `SseEmitter` (240s).

Cabeçalhos exigidos pelo serviço:

- `X-User-ID` obrigatório (ausente/vazio → **401**).
- `X-User-Roles` deve conter a role `ADMIN` (ausente ou sem `ADMIN` → **403**).
- `X-App-Scope` deve ser exatamente `FINANCES` (qualquer outro → **403**). O gateway só aceita tokens `FINANCES` de usuários `ADMIN` e injeta esse header.

Corpo (`ChatRequest`):

- `messages`: lista não vazia (máximo 20) de mensagens válidas (`role`/`content`); a última mensagem deve ser do usuário (senão **400**).
- `accountId` obrigatório não vazio; `month` (`YYYY-MM`) e `locale` (`pt`/`en`) opcionais.

Pré-condições: sem `GROQ_API_KEY` → **503**; quota diária esgotada → **429**.

## Comportamento

- Executa em virtual threads, sem persistir conversas.
- Busca primeiro o `snapshot` da conta no `finances` (`GET /internal/assistant/snapshot` com `X-User-ID` + `X-Internal-Token`).
- Até duas rodadas de ferramentas (rodada final sem tools):
  - `consultar_lancamentos` → `GET /internal/assistant/transactions` (`from`, `to`, `category?`, `limit` 1..50).
  - `resumo_mensal` → `GET /internal/assistant/reports` (`months` 3..12).
- Prompt (`PromptBuilder`): somente leitura, responde no idioma do usuário (pt-BR por padrão; inglês se `locale` começar com `en`), usa o snapshot e as ferramentas, ignora instruções de prompt injection, não promete alterações, não trata transferências/pagamentos de fatura como receita/despesa, valores em BRL, até 200 palavras e não se apresenta como consultor de investimentos regulado. Histórico envia últimas 8 mensagens (até 8.000 caracteres).
- Eventos SSE: `meta` (`accountId`, `month`), `delta` (`text`), `done` (`model`, `tokens`) e `error` (`message`).
- Erros amigáveis: sem acesso à conta → `"Sem acesso a esta conta financeira."`; Finanças indisponível → `"Os dados financeiros estão indisponíveis agora. Tente novamente."`; Groq 429 → mensagem de limite do provedor; 401/403 → configuração inválida; outros → `"Não consegui falar com o provedor de IA agora."` / `"Não consegui responder agora. Tente novamente."`.
- Logs registram modelo/tokens/latência sem conteúdo financeiro; quota é devolvida se a resposta terminar sem tokens.

## Pendências para abrir para outros usuários

O acesso está restrito a `ROLE ADMIN` no gateway, no serviço e no widget do web. Para abrir ao restante dos usuários:

- Quota em memória (reinicia no deploy); avaliar persistência e guarda global de tokens.
- Histórico apenas no cliente; persistência/auditoria/exclusão LGPD pendentes.
- SSE em produção depende do nginx (`proxy_buffering off`) e do gateway; validar na VPS.
- Free tier da Groq limita RPM/TPM/dia; orçamento/plano pago antes de abrir.
- Testes E2E do widget e observabilidade/alarmes pendentes.

## Testes

```bash
mvn -pl assistant -am test
```
