# Common

Módulo Maven compartilhado (biblioteca, **não deployável**) com os contratos e utilitários usados pelos demais serviços. O pacote base é `com.edu.silva.common`.

## Conteúdo

- **Respostas**: `DefaultResponse` (envelope `message`/`data`/`links`, com helpers para paginação e item) e `PageResponse`.
- **Observabilidade/auditoria**: `Logger` (log de requisição com usuário, método, rota, serviço, IP), `AuditLogger` e `LogEvent`.
- **Mensageria**: `EmailDTO` e `EmailType` — contrato da fila `default.notifications` consumida pelo `notifications` (`NEW_USER`, `APP_ACCESS`, `PASSWORD_RESET`, `FITNESS_INVITE`, `FINANCES_ACCOUNT_INVITE`, `FINANCES_ACCOUNT_REMOVED`).
- **Roles e escopo**: `AppScope` — mapeia cada aplicação (`ADMIN`, `BUDGETS`, `FINANCES`, `STUDY`, `FITNESS`) para as roles aceitas (`allows`) e roles de auto-cadastro (`signupRoles`), além de `fromService` para resolver o app pelo nome do serviço no gateway.
- **Status e LGPD**: `Status`, `SqlResourceExecutor` e `LgpdCoverageVerifier` — carregam o SQL de purga dos serviços e comparam a cobertura de tabelas/colunas de dono com o schema, usado pelo `LgpdPurgeInstaller` e pelos testes `LgpdPurgeCoverageTest`.

## Build e testes

```bash
mvn -pl common test
```

Ou, na raiz, `mvn clean verify` para compilar e testar todos os módulos. Por ser uma dependência interna, o CI não gera imagem Docker para o `common`; mudanças nele afetam os serviços que o declaram como dependência.
