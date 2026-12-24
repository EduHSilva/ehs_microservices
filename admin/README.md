# Admin

Painel **Spring Boot Admin** para monitoramento das instâncias registradas no Eureka (status, health, detalhes, logfile e actuators expostos pelos serviços).

## Configuração

- Porta: `9091`; sem banco; descobre instâncias via Eureka (`EUREKA_CLIENT_SERVICEURL_DEFAULTZONE`, padrão `http://localhost:8761/eureka/`, `instance-prefer-ip=true`).
- `spring.boot.admin.instance-proxy.ignored-headers=X-Forwarded-Prefix` evita repassar o prefixo `/admin` do nginx aos serviços (senão o `ForwardedHeaderFilter` reescreveria os paths de actuator).
- Login próprio (`SecurityConfig`): sessão com formulário `/login`, usuário/senha em `ADMIN_MONITOR_USER`/`ADMIN_MONITOR_PASSWORD` (padrão de dev `admin`/`change-me`), senha codificada em BCrypt em memória. Em produção `docker-compose.prod.yml` exige `ADMIN_MONITOR_PASSWORD`.
- Actuator expõe `health,info,logfile`; `health`/`info` são públicos para healthcheck/Eureka e os detalhes de saúde só aparecem autenticados (`show-details=when-authorized`); `logfile` exige login. Log em `${LOG_FILE:/tmp/app.log}` (rolling 10 MB, 5 arquivos).
- `server.forward-headers-strategy=framework`.

## Acesso

- **Dev**: nginx publica `/admin` e `/admin/` (proxy para `admin:9091/`); o gateway também tem rota explícita `/admin/**` → `lb://admin` (sem JWT, porque o admin tem login próprio). O gateway envia `X-Forwarded-Prefix: /admin` para a UI e o login funcionarem sob o prefixo. Acesse com o usuário configurado em `ADMIN_MONITOR_USER`/`ADMIN_MONITOR_PASSWORD`.
- **Produção**: `infra/nginx/prod/snippets/internal.conf` devolve **404** para `/admin`, `/admin/`, `/rabbitmq` e endpoints `/actuator`; o compose liga a porta `127.0.0.1:9091` no host. O acesso é por túnel SSH:

```bash
ssh -L 9091:127.0.0.1:9091 -L 15672:127.0.0.1:15672 usuario@host
# Admin:    http://localhost:9091
# RabbitMQ: http://localhost:15672/rabbitmq/
```

O próprio Spring Boot Admin continua consultando os actuators diretamente pela rede interna do Docker.

## Segurança

O painel exige login por sessão em todas as rotas da UI e da API (`/instances/**` incluído); somente `/login`, assets, `/error`, `/actuator/health` e `/actuator/info` ficam sem autenticação. Em produção o nginx continua devolvendo 404 para `/admin` e a porta `9091` fica em `127.0.0.1`, com acesso por túnel SSH; o login protege também o acesso direto pelo túnel e a rota `lb://admin` do gateway. Troque `ADMIN_MONITOR_PASSWORD` em produção e não reutilize a senha do seed administrativo do `users`.

## Build e testes

```bash
mvn -pl admin -am test
```
