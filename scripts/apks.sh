#!/usr/bin/env bash
# Gera APKs de debug de todos os projetos EHS que têm app Android.
#
# Apps com API (finances, fitness, study, shops) são compilados em dois sabores:
#   local -> http://10.0.2.2/        (localhost da máquina visto pelo emulador)
#   prod  -> https://www.appsehs.com/
# Todos os apps atuais usam API; o sabor offline continua aceito para apps futuros offline.
#
# Uso:
#   ./apks.sh                       # local + prod (todos os apps)
#   ./apks.sh prod                  # só produção
#   ./apks.sh local                 # só local
#   ./apks.sh offline               # só apps offline (atualmente nenhum)
#   ./apks.sh prod finances         # produção, só o app de Finanças
#   ./apks.sh local finances study  # local, só Finanças e Estudos
#
# Ambientes: local, prod, offline. Apps: finances, fitness, study, shops
# (aceita também ehs_finances etc.). Sem ambiente = todos; sem app = todos.
#
# Variáveis:
#   EHS_PROJECTS_ROOT   raiz com as pastas ehs_* (padrão: pasta acima deste repositório)
#   LOCAL_API_BASE_URL  URL dos builds locais (padrão: http://10.0.2.2/)
#   PROD_API_BASE_URL   URL dos builds de produção (padrão: https://www.appsehs.com/)
#   OUT_DIR             destino dos APKs (padrão: <raiz>/apks-debug)
#
# A URL vem de local.properties (buildConfigField), então o script reescreve a
# chave durante o build e restaura o arquivo original ao final.
# Os APKs usam a assinatura de debug do Gradle — instalam por adb, não vão para loja.
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="${EHS_PROJECTS_ROOT:-$(cd "$SCRIPT_DIR/../.." && pwd)}"
LOCAL_API_BASE_URL="${LOCAL_API_BASE_URL:-http://10.0.2.2/}"
PROD_API_BASE_URL="${PROD_API_BASE_URL:-https://www.appsehs.com/}"
OUT_DIR="${OUT_DIR:-$ROOT/apks-debug}"

# projeto|slug|chave em local.properties (vazio = app offline)
APPS=(
  "ehs_finances|finances|ehs.finances.apiBaseUrl"
  "ehs_fitness|fitness|fitness.apiBaseUrl"
  "ehs_study|study|studyflow.apiBaseUrl"
  "ehs_shops|shops|ehs.shops.apiBaseUrl"
)

log() { printf '\n\033[1m==> %s\033[0m\n' "$*"; }
warn() { printf '\033[33m%s\033[0m\n' "$*"; }

if [ ! -d "$ROOT" ]; then
  echo "ERRO: raiz de projetos não encontrada: $ROOT"
  exit 1
fi

usage() {
  cat <<'USAGE'
Uso: apks.sh [ambiente...] [app...]

Ambientes: local, prod, offline   (sem ambiente = local e prod; offline só para apps offline)
Apps:      finances, fitness, study, shops   (sem app = todos)

Exemplos:
  bash apks.sh prod
  bash apks.sh local finances
  bash apks.sh prod finances fitness
USAGE
}

ENVS=()
APPS_FILTER=()

for arg in "$@"; do
  case "$arg" in
    -h|--help)
      usage
      exit 0
      ;;
    local|prod|offline)
      ENVS+=("$arg")
      ;;
    finances|fitness|study|shops)
      APPS_FILTER+=("$arg")
      ;;
    ehs_finances|ehs_fitness|ehs_study|ehs_shops)
      APPS_FILTER+=("${arg#ehs_}")
      ;;
    *)
      echo "ERRO: argumento inválido: $arg" >&2
      usage >&2
      exit 1
      ;;
  esac
done

if [ ${#ENVS[@]} -eq 0 ]; then
  ENVS=(local prod)
fi

want_env() { for e in "${ENVS[@]}"; do [ "$e" = "$1" ] && return 0; done; return 1; }

want_app() {
  [ ${#APPS_FILTER[@]} -eq 0 ] && return 0
  for a in "${APPS_FILTER[@]}"; do [ "$a" = "$1" ] && return 0; done
  return 1
}

app_version() {
  sed -n 's/^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"\(.*\)".*/\1/p' "$1/app/build.gradle.kts" | head -n 1
}

set_api_url() { # <local.properties> <chave> <url>
  local file="$1" key="$2" url="$3"
  awk -v key="$key" 'BEGIN { re = "^[[:space:]]*" key "=" } $0 !~ re { print }' "$file" > "$file.ehsapk.tmp"
  printf '%s=%s\n' "$key" "$url" >> "$file.ehsapk.tmp"
  mv -f "$file.ehsapk.tmp" "$file"
}

check_buildconfig() { # <pasta do app> <url>
  local appdir="$1" url="$2" bc
  bc="$(find "$appdir/app/build/generated/source/buildConfig/debug" -name BuildConfig.java 2>/dev/null | head -n 1)"
  if [ -z "$bc" ] || ! grep -qF "\"$url\"" "$bc"; then
    echo "ERRO: BuildConfig não confirma a URL $url (arquivo: ${bc:-não encontrado})"
    return 1
  fi
}

build_app() { # <projeto> <slug> <chave> <rótulo> <url ou "-">
  local project="$1" slug="$2" key="$3" label="$4" url="$5"
  local appdir="$ROOT/$project/app"
  local lp="$appdir/local.properties"
  local backup version apk out

  log "[$label] $project ($url)"

  if [ ! -d "$appdir" ]; then echo "ERRO: $appdir não existe."; return 1; fi
  if [ ! -f "$lp" ]; then
    echo "ERRO: $lp não existe (necessário para sdk.dir). Abra o projeto no Android Studio uma vez."
    return 1
  fi

  version="$(app_version "$appdir")"
  [ -n "$version" ] || version="dev"

  backup="$(mktemp)"
  cp "$lp" "$backup"

  (
    # Restaura local.properties mesmo se o build falhar no meio.
    trap 'cp -f "$backup" "$lp"; rm -f "$backup"' EXIT
    if [ -n "$key" ]; then set_api_url "$lp" "$key" "$url"; fi
    cd "$appdir" || exit 1
    ./gradlew --console=plain -q :app:assembleDebug
  ) || { echo "ERRO: assembleDebug falhou em $project ($label)."; return 1; }

  if [ -n "$key" ]; then
    check_buildconfig "$appdir" "$url" || return 1
  fi

  apk="$appdir/app/build/outputs/apk/debug/app-debug.apk"
  if [ ! -f "$apk" ]; then echo "ERRO: APK não encontrado em $apk"; return 1; fi

  mkdir -p "$OUT_DIR/$label"
  out="$OUT_DIR/$label/$slug-$version-$label-debug.apk"
  cp "$apk" "$out" || return 1
  echo "OK: $out"
}

BUILT=()
FAILED=()

record() { if [ "$1" -eq 0 ]; then BUILT+=("$2"); else FAILED+=("$2"); fi; }

for entry in "${APPS[@]}"; do
  IFS='|' read -r project slug key <<< "$entry"

  if ! want_app "$slug"; then
    continue
  fi

  if [ -z "$key" ]; then
    # App offline: um único APK, sem escolha local/prod.
    if want_env offline; then
      build_app "$project" "$slug" "" "offline" "-"
      record $? "$project (offline)"
    elif [ ${#APPS_FILTER[@]} -gt 0 ]; then
      warn "$project só gera o sabor offline — ignorado neste filtro."
    fi
    continue
  fi

  if ! want_env local && ! want_env prod; then
    if [ ${#APPS_FILTER[@]} -gt 0 ]; then
      warn "$project não tem sabor offline — use local ou prod."
    fi
    continue
  fi

  if want_env local; then
    build_app "$project" "$slug" "$key" "local" "$LOCAL_API_BASE_URL"
    record $? "$project (local)"
  fi

  if want_env prod; then
    build_app "$project" "$slug" "$key" "prod" "$PROD_API_BASE_URL"
    record $? "$project (prod)"
  fi
done

if [ ${#BUILT[@]} -eq 0 ] && [ ${#FAILED[@]} -eq 0 ]; then
  warn "Nenhum APK corresponde aos filtros (ambientes: ${ENVS[*]})."
  exit 1
fi

# Índice dos APKs gerados: facilita saber qual é local e qual é produção.
INDEX="$OUT_DIR/INDICE.txt"
mkdir -p "$OUT_DIR"
{
  echo "APKs de debug — gerado em $(date '+%Y-%m-%d %H:%M')"
  echo
  echo "local  -> $LOCAL_API_BASE_URL (10.0.2.2 é o host visto pelo emulador Android)"
  echo "prod   -> $PROD_API_BASE_URL"
  echo "offline-> sem API, dados apenas no dispositivo (nenhum app offline no momento)"
  echo
  echo "Instalação: adb install -r <arquivo.apk>"
  echo "Celular físico no sabor local: use LOCAL_API_BASE_URL=http://<IP-da-máquina>/"
  echo
  find "$OUT_DIR" -name '*-debug.apk' -printf '%p\n' 2>/dev/null | sort
} > "$INDEX"

printf '\n'
echo "APKs em: $OUT_DIR"
echo "Índice:  $INDEX"
echo "Gerados: ${#BUILT[@]}"
if [ ${#FAILED[@]} -gt 0 ]; then
  warn "Falhas:"
  printf ' - %s\n' "${FAILED[@]}"
  exit 1
fi
