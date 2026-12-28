#!/usr/bin/env bash
# Atualiza a stack da VPS: microservices e/ou sites.
#
# Para cada pasta: git pull --ff-only -> docker compose pull -> up -d --force-recreate --wait.
# Na stack de microservices o IMAGE_TAG é fixado no commit puxado (:<sha> no GHCR);
# em --wait o deploy falha se algum container não ficar healthy.
# Uma falha em uma pasta não interrompe as demais; o resumo final lista o que falhou.
#
# Uso:
#   SSH_TARGET=root@host ./deploy.sh                # microservices + todos os sites
#   SSH_TARGET=root@host ./deploy.sh all            # idem
#   SSH_TARGET=root@host ./deploy.sh sites          # só os sites (todos)
#   SSH_TARGET=root@host ./deploy.sh sites finances study
#   SSH_TARGET=root@host ./deploy.sh microservices  # só a stack de microservices
#   SSH_TARGET=root@host ./deploy.sh microservices users gateway
#
# Na stack de microservices, nomes extras restringem o pull/up aos serviços do compose
# (o git pull continua sendo da stack inteira). Nos sites, os nomes casam com a pasta
# em SITES_DIR, com ou sem o prefixo `ehs_` (ex.: finances, ehs_finances).
#
# Variáveis:
#   SSH_TARGET          obrigatório: user@host ou alias do ~/.ssh/config
#   MICROSERVICES_DIR   stack dos microservices (padrão: /opt/stacks/microservices)
#   SITES_DIR           pasta com um subdiretório por site (padrão: /opt/stacks/sites)
#
# Se o docker do servidor exigir sudo com senha, o script aloca um TTY e pede a
# senha uma única vez (rode a partir de um terminal interativo).
set -euo pipefail

SSH_TARGET="${SSH_TARGET:-}"
MICROSERVICES_DIR="${MICROSERVICES_DIR:-/opt/stacks/microservices}"
SITES_DIR="${SITES_DIR:-/opt/stacks/sites}"

usage() {
  cat <<'USAGE'
Uso: deploy.sh [alvo] [nomes...]

Alvos:
  (vazio) / all        microservices + todos os sites
  sites [nomes...]     só os sites (sem nomes = todos)
  microservices [svcs] só a stack de microservices (sem nomes = stack inteira)

Exemplos:
  SSH_TARGET=root@host bash deploy.sh sites
  SSH_TARGET=root@host bash deploy.sh sites finances study
  SSH_TARGET=root@host bash deploy.sh microservices
  SSH_TARGET=root@host bash deploy.sh microservices users gateway
USAGE
}

MODE="all"
SITE_FILTER=()
SERVICE_FILTER=()

case "${1:-}" in
  -h|--help)
    usage
    exit 0
    ;;
  all)
    MODE="all"
    shift
    ;;
  sites)
    MODE="sites"
    shift
    ;;
  microservices|micro)
    MODE="microservices"
    shift
    ;;
  "")
    ;;
  *)
    echo "ERRO: alvo desconhecido: $1" >&2
    usage >&2
    exit 2
    ;;
esac

if [ "$MODE" = "all" ] && [ $# -gt 0 ]; then
  echo "ERRO: 'all' não aceita nomes; use 'sites' ou 'microservices' para filtrar." >&2
  exit 2
fi

for name in "$@"; do
  if ! [[ "$name" =~ ^[A-Za-z0-9._-]+$ ]]; then
    echo "ERRO: nome inválido: $name" >&2
    exit 2
  fi
  if [ "$MODE" = "sites" ]; then
    SITE_FILTER+=("$name")
  else
    SERVICE_FILTER+=("$name")
  fi
done

if [ -z "$SSH_TARGET" ]; then
  echo "Defina o destino SSH, ex.: SSH_TARGET=root@host $0" >&2
  exit 2
fi

SITE_ARG="${SITE_FILTER[*]-}"
SERVICE_ARG="${SERVICE_FILTER[*]-}"

case "$MODE" in
  all)
    echo "Atualizando $MICROSERVICES_DIR e todos os sites em $SSH_TARGET ..."
    ;;
  sites)
    if [ -z "$SITE_ARG" ]; then
      echo "Atualizando todos os sites em $SSH_TARGET ..."
    else
      echo "Atualizando sites em $SSH_TARGET: $SITE_ARG"
    fi
    ;;
  microservices)
    if [ -z "$SERVICE_ARG" ]; then
      echo "Atualizando $MICROSERVICES_DIR em $SSH_TARGET ..."
    else
      echo "Atualizando serviços em $MICROSERVICES_DIR ($SSH_TARGET): $SERVICE_ARG"
    fi
    ;;
esac

SSH_OPTS=(-o ConnectTimeout=15)

# Preflight: o docker precisa de sudo neste servidor?
if ssh "${SSH_OPTS[@]}" "$SSH_TARGET" 'docker info' >/dev/null 2>&1; then
  NEED_SUDO=0
elif ssh "${SSH_OPTS[@]}" "$SSH_TARGET" 'command -v sudo >/dev/null 2>&1 && command -v docker >/dev/null 2>&1'; then
  NEED_SUDO=1
else
  echo "Erro: docker não encontrado no servidor (e sudo sem docker, ou sem acesso)." >&2
  exit 3
fi

REMOTE_SCRIPT="$(mktemp)"
trap 'rm -f "$REMOTE_SCRIPT"' EXIT

cat > "$REMOTE_SCRIPT" <<'REMOTE'
set -uo pipefail

MODE="$1"
MICROSERVICES_DIR="$2"
SITES_DIR="$3"
SITE_FILTER="$4"
SERVICE_FILTER="$5"
FAILURES=()

# Filtros chegam como nomes separados por espaço (validados no lado local).
SITE_NAMES=()
for name in $SITE_FILTER; do SITE_NAMES+=("$name"); done
SERVICE_NAMES=()
for name in $SERVICE_FILTER; do SERVICE_NAMES+=("$name"); done

log() { printf '\n\033[1m==> %s\033[0m\n' "$*"; }
warn() { printf '\033[33m%s\033[0m\n' "$*"; }

if [ "${REMOTE_USE_SUDO:-0}" = "1" ]; then
  # Pede a senha uma vez (TTY alocado pelo ssh -t); depois usa -n para não repetir.
  sudo -v || { echo "sudo: não foi possível autenticar." >&2; exit 2; }
  dc() { sudo -n docker compose "$@"; }
else
  dc() { docker compose "$@"; }
fi

find_compose() {
  local candidate
  for candidate in docker-compose.prod.yml docker-compose.yml docker-compose.yaml compose.yaml compose.yml; do
    if [ -f "$candidate" ]; then printf '%s\n' "$candidate"; return 0; fi
  done
  return 1
}

resolve_site() {
  local name="$1" candidate
  for candidate in "$SITES_DIR/$name" "$SITES_DIR/ehs_$name"; do
    if [ -d "$candidate" ]; then printf '%s\n' "$candidate"; return 0; fi
  done
  return 1
}

update_stack() { # <diretório> [serviços do compose...]
  # Subshell: IMAGE_TAG exportado para a stack de microservices não vaza para os sites.
  (
    local dir="$1" file
    shift

    if [ ! -d "$dir" ]; then
      warn "Pasta não encontrada: $dir"
      exit 1
    fi
    cd "$dir" || exit 1

    if [ -d .git ]; then
      # --ff-only: falha em vez de criar merge inesperado no servidor.
      git pull --ff-only || exit 1
    else
      warn "Sem .git em $dir — pulando git pull."
    fi

    # Stack de microservices: fixa a imagem no commit recém-puxado (o workflow
    # publica :<sha> no GHCR). A variável de ambiente vence o IMAGE_TAG do .env,
    # então o deploy fica reproduzível e o rollback é só voltar o SHA.
    if [ "$dir" = "$MICROSERVICES_DIR" ] && [ -d .git ]; then
      IMAGE_TAG="$(git rev-parse HEAD)" || exit 1
      export IMAGE_TAG
      echo "Imagem: IMAGE_TAG=$IMAGE_TAG"
    fi

    if ! file="$(find_compose)"; then
      warn "Nenhum arquivo compose em $dir."
      exit 1
    fi
    echo "Compose: $file"

    # --wait: falha o deploy se algum container ficar unhealthy/crash-loop.
    if [ "$#" -gt 0 ]; then
      echo "Serviços: $*"
      dc -f "$file" pull "$@" || exit 1
      dc -f "$file" up -d --force-recreate --wait --wait-timeout 300 "$@" || exit 1
    else
      dc -f "$file" pull || exit 1
      dc -f "$file" up -d --force-recreate --wait --wait-timeout 300 || exit 1
    fi
  )
}

if [ "$MODE" != "sites" ]; then
  if [ ${#SERVICE_NAMES[@]} -gt 0 ]; then
    log "Stack de microservices: $MICROSERVICES_DIR (serviços: ${SERVICE_NAMES[*]})"
    update_stack "$MICROSERVICES_DIR" "${SERVICE_NAMES[@]}" || FAILURES+=("$MICROSERVICES_DIR")
  else
    log "Stack de microservices: $MICROSERVICES_DIR"
    update_stack "$MICROSERVICES_DIR" || FAILURES+=("$MICROSERVICES_DIR")
  fi
fi

if [ "$MODE" != "microservices" ]; then
  if [ ${#SITE_NAMES[@]} -eq 0 ]; then
    for dir in "$SITES_DIR"/*/; do
      dir="${dir%/}"
      [ -d "$dir" ] || continue
      log "Site: $dir"
      update_stack "$dir" || FAILURES+=("$dir")
    done
  else
    for name in "${SITE_NAMES[@]}"; do
      if ! dir="$(resolve_site "$name")"; then
        warn "Site '$name' não encontrado em $SITES_DIR."
        FAILURES+=("$name (não encontrado)")
        continue
      fi
      log "Site: $dir"
      update_stack "$dir" || FAILURES+=("$dir")
    done
  fi
fi

printf '\n'
if [ ${#FAILURES[@]} -eq 0 ]; then
  echo "Concluído: tudo atualizado."
else
  echo "Concluído com falhas em:"
  printf ' - %s\n' "${FAILURES[@]}"
  exit 1
fi
REMOTE

REMOTE_PATH="/tmp/ehs-deploy-$$.sh"
ssh "${SSH_OPTS[@]}" "$SSH_TARGET" "cat > '$REMOTE_PATH'" < "$REMOTE_SCRIPT"

REMOTE_ARGS="bash '$REMOTE_PATH' '$MODE' '$MICROSERVICES_DIR' '$SITES_DIR' '$SITE_ARG' '$SERVICE_ARG'; rc=\$?; rm -f '$REMOTE_PATH'; exit \$rc"

if [ "$NEED_SUDO" = "1" ]; then
  echo "O servidor exige sudo: informe a senha quando solicitado (uma vez)."
  ssh -t "${SSH_OPTS[@]}" "$SSH_TARGET" "REMOTE_USE_SUDO=1 $REMOTE_ARGS"
else
  ssh "${SSH_OPTS[@]}" "$SSH_TARGET" "$REMOTE_ARGS"
fi
