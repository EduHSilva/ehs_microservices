# Admin

Painel **Spring Boot Admin** para monitoramento das instâncias registradas no Eureka (status, health, detalhes, logfile e actuators expostos pelos serviços).

## Configuração

- Porta: `9091`; sem banco; descobre instâncias via Eureka (`EUREKA_CLIENT_SERVICEURL_DEFAULTZONE`, padrão `http://localhost:8761/eureka/`, `instance-prefer-ip=true`).
- `spring.boot.admin.instance-proxy.ignored-headers=X-Forwarded-Prefix` evita repassar o prefixo `/admin` do nginx aos serviços (senão o `ForwardedHeaderFilter` reescreveria os paths de actuator).
- Actuator expõe `health,info,logfile`, com `show-details=always`; log em `${LOG_FILE:/tmp/app.log}` (rolling 10 MB, 5 arquivos).
- `server.forward-headers-strategy=framework`.

## Acesso

- **Dev**: nginx publica `/admin` e `/admin/` (proxy para `admin:9091/`); o gateway também tem rota explícita `/admin/**` → `lb://admin`. No gateway a rota é pública (sem JWT).
- **Produção**: `infra/nginx/prod/snippets/internal.conf` devolve **404** para `/admin`, `/admin/`, `/rabbitmq` e endpoints `/actuator`; o compose liga a porta `127.0.0.1:9091` no host. O acesso é por túnel SSH:

```bash
ssh -L 9091:127.0.0.1:9091 -L 15672:127.0.0.1:15672 usuario@host
# Admin:    http://localhost:9091
# RabbitMQ: http://localhost:15672/rabbitmq/
```

O próprio Spring Boot Admin continua consultando os actuators diretamente pela rede interna do Docker.

## Segurança pendente

A rota do Spring Boot Admin permanece pública no gateway (e o `/admin` de dev no nginx). Antes de qualquer exposição além do túnel SSH, proteger o painel com Basic Auth/sessão ou restrição de IP/rede (ver `TODO.md`).

## Build e testes

```bash
mvn -pl admin -am test
```
