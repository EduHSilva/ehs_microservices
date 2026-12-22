# Notifications

Serviço de e-mail: consome mensagens da fila RabbitMQ `default.notifications`, renderiza templates localizados e envia via SMTP (Gmail), registrando o resultado no banco.

## Configuração

- Porta: `8484`; banco `notifications` (PostgreSQL, Flyway); fila durável `default.notifications` (`broker.queue.email.name`).
- Rabbit: `SPRING_RABBITMQ_HOST/PORT/USERNAME/PASSWORD` (padrão local `localhost:5672`, `guest/guest`).
- SMTP: `smtp.gmail.com:587`, STARTTLS e auth obrigatórios; credenciais em `SPRING_MAIL_USERNAME`/`SPRING_MAIL_PASSWORD` (vazias em dev impedem o envio real).
- Templates Handlebars (`templates/email.hbs`) e i18n (`i18n/messages`, UTF-8, padrão `pt-BR`).
- Actuator/logs padrão (`/actuator/health`, arquivo `${LOG_FILE:/tmp/app.log}`).

## Consumo

`EmailConsumer.listenEmailQueue` recebe `EmailDTO` do `common`:

- `userID`, `username`, `emailTo`, `localeTag`, `emailType`, `btnURL`, `variables` (`title`, `body`, `username`, `buttonUrl`, `buttonLabel`).
- Tipos tratados (`EmailType`): `NEW_USER`, `APP_ACCESS`, `PASSWORD_RESET`, `FITNESS_INVITE`, `FINANCES_ACCOUNT_INVITE`, `FINANCES_ACCOUNT_REMOVED`. Tipo desconhecido ou nulo é ignorado; locale ausente/ inválido cai em `pt-BR`; `username` em branco usa o e-mail.
- Cada envio gera um registro `Email` com status `SENT` ou `ERROR` (e mensagem de erro).

Os produtores são `users` (cadastro/vínculo/reset), `fitness` (convite de aluno) e `finances` (convite/remoção de membro de conta).

## Endpoints

- `GET /notifications/` (interno `GET /`) → `"Email service on"`.
- `GET /notifications/admin/queue-stats` — estatísticas da fila: nome, mensagens prontas, consumidores, enviados, erros, data/hora e destinatário mascarado do último erro. Exige token com role `ADMIN` no gateway.
- `GET /notifications/admin/emails?page=0&size=10` — histórico paginado (`page >= 0`, `size` limitado a 1..100) com `id`, `userID`, `emailFrom`, `emailTo`, `subject`, `sentDate`, `status`. Exige `ADMIN`.

## Testes

```bash
mvn -pl notifications -am test
```

Cobrem o consumidor (tipos/locale/nulos), montagem de templates/assuntos, serviço de envio, estatísticas e controllers administrativos.
