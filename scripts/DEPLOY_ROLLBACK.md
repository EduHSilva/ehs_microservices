# Backup e rollback — produção

Runbook operacional da stack de produção em `/opt/stacks/microservices` e dos sites em
`/opt/stacks/sites/`.

## Responsáveis

- **Decisão e execução do deploy/rollback:** Eduardo Henrique (responsável pelo ambiente de produção).
- **Registro do incidente e comunicação:** o mesmo responsável.
- Em incidente P0, priorizar a contenção/rollback e registrar os detalhes logo em seguida.

## Escopo e regras de preservação

- Stack de microservices: `/opt/stacks/microservices`, compose `docker-compose.prod.yml`.
- Sites/SPAs: um diretório por site em `/opt/stacks/sites/`, cada um com seu `docker-compose.prod.yml`.
- Bancos PostgreSQL (9): `users`, `payments`, `budgets`, `shops`, `notifications`, `finances`, `tasks`, `health`, `study`.
- Volumes nomeados que **não podem ser apagados**: `postgres-data`, `rabbitmq-data`, `letsencrypt`.
- Nunca executar `docker compose down -v`, remover volumes ou apagar certificados para tentar corrigir deploy.
- Nunca imprimir `.env`, senhas, tokens ou segredos em logs/terminal. Evitar `docker compose config`,
  que resolve o `.env` e exibe os valores; usar `docker compose ps/images` para inventário.
- O servidor exige `sudo` para acessar o Docker; os comandos abaixo assumem execução via SSH no servidor.

## Backup obrigatório antes do deploy

Gerar um diretório novo por deploy, com permissão restrita (`700` no diretório e `600` nos arquivos).
O backup de referência validado em 2026-12-28 está em
`/home/eduardohenrique/ehs-backups/20261228-173323` (8 dumps `PGDMP`, `.env`, inventário de imagens/containers,
git HEAD e `SHA256SUMS` conferidos).

No servidor:

```bash
set -euo pipefail
cd /opt/stacks/microservices

STAMP="$(date -u +%Y%m%d-%H%M%S)"
OUT="/var/backups/ehs/$STAMP"
sudo install -d -m 700 -o "$(id -u)" -g "$(id -g)" "$OUT"

DBS="users payments budgets shops notifications finances tasks health study"
for db in $DBS; do
  sudo docker compose -f docker-compose.prod.yml exec -T postgres \
    sh -c 'pg_dump -U "$POSTGRES_USER" -Fc "$1"' _ "$db" > "$OUT/$db.dump"
  sudo chmod 600 "$OUT/$db.dump"
done

sudo docker compose -f docker-compose.prod.yml ps > "$OUT/compose-ps.txt"
sudo docker compose -f docker-compose.prod.yml images > "$OUT/compose-images.txt"
git rev-parse HEAD > "$OUT/git-head.txt"
sudo cp .env "$OUT/dotenv.backup"
sudo chmod 600 "$OUT"/*.txt "$OUT/dotenv.backup"

# Inventário dos sites (versão, imagem e .env quando existir).
for dir in /opt/stacks/sites/*/; do
  [ -d "$dir/.git" ] || continue
  name="$(basename "$dir")"
  (cd "$dir" && git rev-parse HEAD) > "$OUT/site-$name-head.txt"
  (cd "$dir" && sudo docker compose -f docker-compose.prod.yml images) > "$OUT/site-$name-images.txt"
  if [ -f "$dir/.env" ]; then
    sudo cp "$dir/.env" "$OUT/site-$name.env.backup"
    sudo chmod 600 "$OUT/site-$name.env.backup"
  fi
  sudo chmod 600 "$OUT/site-$name-head.txt" "$OUT/site-$name-images.txt"
done

sudo chown -R "$(id -u):$(id -g)" "$OUT"
sudo chmod -R go-rwx "$OUT"

(cd "$OUT" && find . -maxdepth 1 -type f ! -name SHA256SUMS -printf '%f\n' | sort \
  | xargs -I{} sha256sum "{}" > SHA256SUMS)
```

Validação mínima (obrigatória):

```bash
cd /var/backups/ehs/<STAMP>
sha256sum -c SHA256SUMS
for f in *.dump; do
  printf '%s ' "$f"
  head -c 5 "$f" | od -An -tc | tr -d ' \n'
  echo
done
```

Todos os arquivos devem retornar `OK` e os dumps devem começar com `PGDMP`. Copiar o diretório para
fora do servidor (ex.: `/home/eduardohenrique/ehs-backups/<STAMP>`) e conferir o SHA256 antes de seguir.

### Versão imutável para rollback

Antes de subir a nova versão, registrar a tag/commit atual e preferir `IMAGE_TAG=<commit-sha>` nos `.env`
em vez de `latest`. O workflow de build publica imagens com `:<commit-sha>`; com isso o rollback de
aplicação é feito apenas trocando `IMAGE_TAG` para o valor anterior salvo no backup.

O `scripts/deploy.sh` já exporta `IMAGE_TAG=<sha do commit puxado>` para a stack de microservices (a
variável de ambiente vence o `.env`) e sobe com `up -d --wait`, falhando se algum container não ficar
healthy. O `IMAGE_TAG` do `.env` só precisa ser ajustado em rollback ou em `docker compose` manual.

Se o deploy anterior estiver em `latest`, preservar a tag/imagem antiga antes do `pull`:

```bash
# Usa os IDs de imagem registrados em compose-images.txt para criar uma tag de retorno local.
OLD_TAG="rollback-$(date -u +%Y%m%d%H%M%S)"
tail -n +2 "$BACKUP_DIR/compose-images.txt" | while read -r cname repo tag platform image_id rest; do
  case "$repo" in
    ghcr.io/*) sudo docker image tag "$image_id" "$repo:$OLD_TAG" ;;
  esac
done
```

Anotar o valor de `OLD_TAG` (ou o commit anterior) no registro do deploy. No rollback de aplicação,
trocar somente `IMAGE_TAG` no `.env` para `OLD_TAG`/commit anterior antes de recriar os containers.

## Matriz de decisão do rollback

| Situação | Ação |
| --- | --- |
| Erro funcional, visual ou de API sem migração destrutiva de dados | Rollback somente da aplicação/site/serviço afetado |
| Falha isolada em um site/SPA | Rollback somente do site em `/opt/stacks/sites/<site>` |
| Falha em um serviço específico da stack | Rollback somente do serviço/versão anterior |
| Migração com perda/corrupção de dados ou inconsistência grave no banco | Restaurar o banco do backup + reconciliar integrações |

Regra geral: preferir rollback de aplicação ao restore de banco. Restaurar banco descarta dados gravados
depois do backup e exige parada de escritas e reconciliação com Stripe.

## Rollback de aplicação (sem restaurar banco)

### Microservices

```bash
cd /opt/stacks/microservices

# Se o .env foi alterado no deploy, voltar a cópia do backup.
sudo cp "$BACKUP_DIR/dotenv.backup" .env
sudo chmod 600 .env

# Usar a tag/commit anterior (ou a tag OLD_TAG criada antes do pull).
# Editar somente IMAGE_TAG no .env sem imprimir segredos.
sudo docker compose -f docker-compose.prod.yml pull
sudo docker compose -f docker-compose.prod.yml up -d --force-recreate
```

Se a imagem anterior já estiver local com a `OLD_TAG`, não é necessário `pull`:

```bash
sudo docker compose -f docker-compose.prod.yml up -d --force-recreate --no-build
```

Para rollback apenas de um serviço, informar o nome no final:

```bash
sudo docker compose -f docker-compose.prod.yml pull users gateway
sudo docker compose -f docker-compose.prod.yml up -d --force-recreate users gateway
```

### Sites/SPAs

```bash
cd /opt/stacks/sites/<site>

# Restaurar o .env do site, se alterado.
sudo cp "$BACKUP_DIR/site-<site>.env.backup" .env
sudo chmod 600 .env

# Aplicar a tag/commit anterior no IMAGE_TAG e recriar o container do site.
sudo docker compose -f docker-compose.prod.yml pull
sudo docker compose -f docker-compose.prod.yml up -d --force-recreate
```

Se houver mudança de código no repositório do site, conferir o HEAD salvo em
`site-<site>-head.txt` antes de rebuildar; para imagens publicadas no GHCR, o `IMAGE_TAG` anterior é
suficiente.

## Restauração de banco (último recurso)

Executar somente com o banco em manutenção e o backup validado. Antes de começar, copiar o diretório do
backup para o servidor (ex.: `/var/backups/ehs/<STAMP>`) e confirmar o `SHA256SUMS`.

### 1. Parar a stack para evitar escritas

```bash
cd /opt/stacks/microservices
sudo docker compose -f docker-compose.prod.yml stop \
  service-discover admin gateway users payments budgets shops notifications finances assistant tasks study fitness nginx certbot
```

Manter os containers de infraestrutura (`postgres`, `rabbitmq`) e nunca remover volumes.

### 2. Restaurar os 9 bancos

```bash
BACKUP_DIR="/var/backups/ehs/<STAMP>"
cd /opt/stacks/microservices

for db in users payments budgets shops notifications finances tasks health study; do
  echo "Restaurando $db..."
  sudo docker compose -f docker-compose.prod.yml exec -T postgres \
    sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d postgres \
      -c "DROP DATABASE IF EXISTS \"$1\" WITH (FORCE);" \
      -c "CREATE DATABASE \"$1\";"' _ "$db"
  sudo docker compose -f docker-compose.prod.yml exec -T postgres \
    sh -c 'pg_restore --no-owner --exit-on-error -U "$POSTGRES_USER" -d "$1"' _ "$db" \
    < "$BACKUP_DIR/$db.dump"
done
```

Para restaurar apenas um banco, repetir o bloco do banco afetado. Não usar `down -v`.

### 3. Subir a aplicação e validar

```bash
sudo docker compose -f docker-compose.prod.yml up -d --force-recreate
sudo docker compose -f docker-compose.prod.yml ps
sudo docker compose -f docker-compose.prod.yml logs --tail=200 gateway payments users nginx
```

Conferir:

- containers `healthy`/`running` e sem erros repetidos nos logs;
- `curl -fsS https://www.appsehs.com/` e `/app/privacidade/` respondendo;
- login em um app e leitura dos dados restaurados;
- no Admin (via túnel SSH), listagem de usuários e pagamentos/assinaturas carregando.

### 4. Reconciliação pós-restore

Depois de restaurar `payments` e/ou `budgets`:

- conferir eventos/cobranças no Stripe e ressincronizar assinaturas pelo Admin
  (`Pagamentos e assinaturas` → `Ressincronizar` ou `POST /payments/admin/subscriptions/{id}/resync`);
- conferir links de pagamento de orçamentos e créditos do Estudos;
- aguardar o TTL de cache de sessão/entitlements ou reiniciar `gateway` se houver divergência de sessão;
- reenviar webhooks somente se necessário e após conferir a idempotência.

## Registro pós-incidente

Preencher no registro do deploy:

- data/hora de início e detecção;
- versão/tag anterior e versão problemática;
- gatilho do rollback e responsável pela decisão;
- caminho do backup, timestamp e `SHA256` conferido;
- serviços/bancos restaurados e validação executada;
- impacto, duração e ação preventiva.

Manter o backup utilizado até a estabilização e não sobrescrever backups anteriores.
