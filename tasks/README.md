# Tasks

Serviço de tarefas e lembretes compartilhado por **Study** (tarefas/projetos) e **Orçamentos** (lembretes de clientes). O gateway injeta `X-App-Scope` (`STUDY` ou `BUDGETS`) conforme o `aud` do token; o serviço persiste `TaskSource` e só lista/altera tarefas do usuário autenticado com a mesma origem. Escopo inválido → 400; tarefa de outra origem → 404.

## Configuração

- Porta: `8686`; banco `tasks` (PostgreSQL, Flyway, `ddl-auto=validate`); registrado no Eureka; RabbitMQ configurado.
- Swagger: `/tasks/swagger-ui/index.html` (via gateway).
- Identidade: `X-User-ID` (obrigatório) e `X-App-Scope` injetados pelo gateway; fuso do cliente via header `X-Time-Zone` (usado nos cálculos de "hoje" e recorrência; fallback `RequestTimeZone`).
- Rotas externas recebem o prefixo `/tasks`; os mapeamentos internos do controller são a raiz `/`, `/{id}` e `/ping`.

## Endpoints

- `GET /tasks?page=0&size=10&start=yyyy-MM-dd&end=yyyy-MM-dd&projectId=&stageId=` — lista tarefas do intervalo que se sobrepõem às datas (padrão: hoje até hoje+7 dias; `stageId` tem precedência sobre `projectId`). Recalcula atrasos (`refreshDelayedStatus`).
- `GET /tasks/{id}` — detalhe com histórico completo de conclusões diárias.
- `POST /tasks` — cria tarefa (201); `PUT /tasks/{id}` — atualização parcial; `DELETE /tasks/{id}` — remove a tarefa e suas conclusões diárias (hard delete no serviço).
- `GET /tasks/ping`.

## Modelo

- `TaskType`: `UNIQUE`, `DAILY`, `WEEKLY`, `MONTHLY`, `WEEKLY_GOAL`. Todos exceto `UNIQUE` são recorrentes; recorrentes não aceitam status `DELAYED` persistido (recalculado).
- `TaskStatus`: `PENDING`, `WORKING`, `DONE`, `DELAYED`, `DELETED`; `TaskPriority`: `LOW`, `MEDIUM`, `HIGH` (padrão `MEDIUM`; usado pelos lembretes do Orçamentos); `TaskSource`: `STUDY`, `BUDGETS`.
- Campos de criação (`AddTaskDTO`): `title` obrigatório, `details` (até 2000), `type`, `startDate`, `endDate`, `status`, `priority`, `clientId` (cliente do Orçamentos), `projectId`/`stageId` (Study), `recurrenceDays` (ISO 1..7, para `WEEKLY`), `recurrenceDayOfMonth` (1..31, para `MONTHLY`; ajustado em meses menores), `weeklyGoal` (1..7, para `WEEKLY_GOAL`).
- `UpdateTaskDTO` aceita todos os campos opcionais, `completionDate` (LocalDate) e `clearClient=true` para desvincular cliente; `details` vazio limpa o texto.
- Resposta (`TaskResponseDTO`): dados da tarefa, `completedDate`, campos de recorrência, `projectId`/`stageId`, `dailyStatistics` (`scheduledDays`, `completedDays`, `skippedDays`, `completedToday`) e `dailyCompletions` (filtradas pelo intervalo na lista; histórico completo no detalhe).
- Recorrência: conclusão diária por tarefa; `WEEKLY_GOAL` cobra a meta semanal. O Study consulta este serviço com `X-User-ID` e `X-Time-Zone` para dashboard/projetos, degradando para lista vazia se o `tasks` falhar.

## Limitações conhecidas

- `UpdateTaskDTO` não permite limpar `endDate`.
- `findAll` não faz clamp de `page`/`size`.
- `WEEKLY_GOAL` em semana parcial ainda exige a meta cheia.

## Testes

```bash
mvn -pl tasks -am test
```
