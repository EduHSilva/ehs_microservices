# Service Discovery

Servidor **Netflix Eureka** (`@EnableEurekaServer`) que registra as instâncias dos microserviços e fornece o registro usado pelo `gateway` e pelo Spring Boot Admin.

## Configuração

- Porta: `8761`.
- Healthcheck: `GET /actuator/health`.
- Não possui banco próprio nem dependências de negócio.
- Em Docker Compose, os serviços registram em `http://service-discover:8761/eureka/` via `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE` (ou `EUREKA_URL` no `fitness`).
- Localmente fora do Docker, os serviços usam `http://localhost:8761/eureka`.

## Rotas e uso

- Painel Eureka: `http://localhost:8761` (dev). Em produção não é publicado diretamente; o gateway expõe as rotas dos serviços registrados e o Spring Boot Admin consulta o registro pela rede interna.
- `spring.application.name` de cada instância define o prefixo no gateway (ex.: `users` → `/users/**`, `fitness` → `/fitness/**`).

## Build e testes

```bash
mvn -pl service-discover -am test
```
