# Payments

Módulo **scaffold** da plataforma: ainda não há cobrança, checkout, link de pagamento, cartão ou recorrência financeira implementados.

## Estado atual

- Porta `8282`; banco `payments` (PostgreSQL, Flyway `V1__init.sql`, `ddl-auto=validate`); registrado no Eureka.
- Único endpoint: `GET /` → texto `"Payment service on"` (via gateway: `GET /payments/`).
- Healthcheck: `GET /actuator/health`; actuator expõe `health,info,metrics,loggers,logfile`.
- Não armazena dados de usuário (por isso não participa da purga LGPD em `scripts/purge-user/README.md`).

## Configuração

- `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` e `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE` (compose).
- Não possui integração com RabbitMQ ou provedores de pagamento neste momento.

## Build e testes

```bash
mvn -pl payments -am test
```
