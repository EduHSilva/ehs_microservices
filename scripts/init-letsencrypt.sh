#!/usr/bin/env bash
# Emite o certificado Let's Encrypt do domínio público e ativa o HTTPS.
#
# Roda a partir da sua máquina (como o deploy.sh), executando na VPS via SSH:
#   SSH_TARGET=root@host CERTBOT_EMAIL=seu@email.com bash scripts/init-letsencrypt.sh
#
# O certificado cobre www.appsehs.com e appsehs.com (o apex redireciona para www).
# Antes de rodar, o código com o bloco 443 precisa estar no servidor; o script faz
# `git pull --ff-only` na stack. Rodar de novo é seguro: se o certificado já existe,
# ele não faz nada.
#
# Variáveis:
#   SSH_TARGET          obrigatório: user@host ou alias do ~/.ssh/config
#   CERTBOT_EMAIL       obrigatório: e-mail de registro no Let's Encrypt
#   MICROSERVICES_DIR   stack no servidor (padrão: /opt/stacks/microservices)
#   DOMAIN              domínio canônico (padrão: www.appsehs.com)
set -euo pipefail

SSH_TARGET="${SSH_TARGET:-}"
STACK_DIR="${MICROSERVICES_DIR:-/opt/stacks/microservices}"
DOMAIN="${DOMAIN:-www.appsehs.com}"
EMAIL="${CERTBOT_EMAIL:-}"
APEX="${DOMAIN#www.}"

if [ -z "$SSH_TARGET" ] || [ -z "$EMAIL" ]; then
  echo "Defina SSH_TARGET e CERTBOT_EMAIL, ex.: SSH_TARGET=root@host CERTBOT_EMAIL=seu@email.com $0" >&2
  exit 2
fi

# Valores vão para o script remoto entre aspas simples: rejeitar aspas/quebras.
if ! [[ "$DOMAIN" =~ ^[A-Za-z0-9.-]+$ ]] || ! [[ "$APEX" =~ ^[A-Za-z0-9.-]+$ ]]; then
  echo "ERRO: domínio inválido: $DOMAIN" >&2
  exit 2
fi
if ! [[ "$EMAIL" =~ ^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+$ ]]; then
  echo "ERRO: e-mail inválido: $EMAIL" >&2
  exit 2
fi
if ! [[ "$STACK_DIR" =~ ^[A-Za-z0-9._/-]+$ ]]; then
  echo "ERRO: MICROSERVICES_DIR inválido: $STACK_DIR" >&2
  exit 2
fi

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
set -euo pipefail

STACK_DIR="$1"
DOMAIN="$2"
APEX="$3"
EMAIL="$4"

if [ "${REMOTE_USE_SUDO:-0}" = "1" ]; then
  sudo -v || { echo "sudo: não foi possível autenticar." >&2; exit 2; }
  dc() { sudo -n docker compose "$@"; }
else
  dc() { docker compose "$@"; }
fi

cd "$STACK_DIR"

if [ -d .git ]; then
  echo "==> Atualizando o código da stack"
  git pull --ff-only
fi

COMPOSE_FILE=docker-compose.prod.yml
CERT_DIR="/etc/letsencrypt/live/${DOMAIN}"

make_dummy_cert() {
  dc -f "$COMPOSE_FILE" run --rm -T --no-deps --entrypoint sh certbot -c "
    set -e
    mkdir -p '${CERT_DIR}'
    if [ ! -s '${CERT_DIR}/fullchain.pem' ]; then
      openssl req -x509 -nodes -newkey rsa:2048 -days 1 \
        -keyout '${CERT_DIR}/privkey.pem' \
        -out '${CERT_DIR}/fullchain.pem' \
        -subj '/CN=${DOMAIN}'
    fi
  "
}

if dc -f "$COMPOSE_FILE" run --rm -T --no-deps --entrypoint sh certbot \
    -c "test -s /etc/letsencrypt/renewal/${DOMAIN}.conf" 2>/dev/null; then
  echo "Certificado de ${DOMAIN} já emitido; garantindo nginx atualizado e renovação ativa."
  dc -f "$COMPOSE_FILE" up -d --force-recreate nginx
  dc -f "$COMPOSE_FILE" up -d certbot
  echo "Pronto. Teste com: curl -I https://${DOMAIN}"
  exit 0
fi

echo "==> Certificado temporário autoassinado (o nginx precisa subir o bloco 443)"
make_dummy_cert

echo "==> Subindo o nginx"
dc -f "$COMPOSE_FILE" up -d --force-recreate nginx

echo "==> Aguardando o desafio ACME responder na porta 80"
# O arquivo de teste é criado dentro do container (root em /var/www/certbot),
# evitando permissão no diretório do host.
dc -f "$COMPOSE_FILE" run --rm -T --no-deps --entrypoint sh certbot -c "
  mkdir -p /var/www/certbot/.well-known/acme-challenge
  printf 'ok' > /var/www/certbot/.well-known/acme-challenge/ping
"
ready=0
for _ in $(seq 1 15); do
if [ "$(dc -f "$COMPOSE_FILE" exec -T nginx wget -q -O - \
  --header="Host: ${DOMAIN}" \
  http://127.0.0.1/.well-known/acme-challenge/ping 2>/dev/null || true)" = "ok" ]; then
    ready=1
    break
  fi
  sleep 1
done
dc -f "$COMPOSE_FILE" run --rm -T --no-deps --entrypoint sh certbot \
  -c "rm -f /var/www/certbot/.well-known/acme-challenge/ping"
if [ "$ready" != "1" ]; then
  echo "O nginx não respondeu o desafio ACME na porta 80." >&2
  exit 1
fi

echo "==> Removendo o certificado temporário"
dc -f "$COMPOSE_FILE" run --rm -T --no-deps --entrypoint sh certbot -c "
  rm -rf '/etc/letsencrypt/live/${DOMAIN}' \
         '/etc/letsencrypt/archive/${DOMAIN}' \
         '/etc/letsencrypt/renewal/${DOMAIN}.conf'
"

echo "==> Emitindo o certificado para ${DOMAIN} e ${APEX}"
if ! dc -f "$COMPOSE_FILE" run --rm -T --no-deps --entrypoint certbot certbot certonly \
  --webroot -w /var/www/certbot \
  --cert-name "${DOMAIN}" \
  -d "${DOMAIN}" -d "${APEX}" \
  --email "${EMAIL}" --agree-tos --no-eff-email; then
  echo "A emissão falhou; restaurando o certificado temporário para o nginx não ficar sem TLS." >&2
  make_dummy_cert
  exit 1
fi

echo "==> Recarregando o nginx e ligando a renovação automática"
dc -f "$COMPOSE_FILE" exec -T nginx nginx -s reload
dc -f "$COMPOSE_FILE" up -d certbot

echo
echo "Pronto. Teste com: curl -I https://${DOMAIN}"
REMOTE

REMOTE_PATH="/tmp/ehs-certbot-$$.sh"
ssh "${SSH_OPTS[@]}" "$SSH_TARGET" "cat > '$REMOTE_PATH'" < "$REMOTE_SCRIPT"

REMOTE_ARGS="bash '$REMOTE_PATH' '$STACK_DIR' '$DOMAIN' '$APEX' '$EMAIL'; rc=\$?; rm -f '$REMOTE_PATH'; exit \$rc"

if [ "$NEED_SUDO" = "1" ]; then
  echo "O servidor exige sudo: informe a senha quando solicitado (uma vez)."
  ssh -t "${SSH_OPTS[@]}" "$SSH_TARGET" "REMOTE_USE_SUDO=1 $REMOTE_ARGS"
else
  ssh "${SSH_OPTS[@]}" "$SSH_TARGET" "$REMOTE_ARGS"
fi
