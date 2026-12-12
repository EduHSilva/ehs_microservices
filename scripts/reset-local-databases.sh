#!/usr/bin/env bash
set -euo pipefail

# Recria os bancos locais declarados em init.sql.
#
# Use quando quiser que o Flyway (serviços Spring) e o runner de migrations do
# fitness criem o schema do zero a partir das migrations versionadas.
#
# ATENÇÃO: este script APAGA todos os dados dos bancos locais.

root_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$root_dir"

if [[ "${1:-}" != "--yes" && "${1:-}" != "-y" ]]; then
    read -r -p "Isso apaga todos os dados dos bancos locais. Continuar? [s/N] " answer
    case "$answer" in
        s|S|y|Y) ;;
        *) echo "Cancelado."; exit 1 ;;
    esac
fi

if ! docker compose ps --services --filter status=running | grep -qx postgres; then
    echo "Subindo o postgres local..."
    docker compose up -d postgres
fi

echo "Aguardando o postgres ficar pronto..."
for _ in $(seq 1 60); do
    if docker compose exec -T postgres pg_isready -U postgres >/dev/null 2>&1; then
        break
    fi
    sleep 1
done

if ! docker compose exec -T postgres pg_isready -U postgres >/dev/null 2>&1; then
    echo "Postgres não ficou pronto a tempo." >&2
    exit 1
fi

databases="$(sed -n 's/^[[:space:]]*CREATE DATABASE[[:space:]]\{1,\}\([^;]*\);.*/\1/p' init.sql)"
if [[ -z "$databases" ]]; then
    echo "Nenhum CREATE DATABASE encontrado em init.sql." >&2
    exit 1
fi

for db in $databases; do
    echo "Recriando banco ${db}..."
    docker compose exec -T postgres psql -U postgres -v ON_ERROR_STOP=1 \
        -c "DROP DATABASE IF EXISTS \"${db}\" WITH (FORCE);" >/dev/null
    docker compose exec -T postgres psql -U postgres -v ON_ERROR_STOP=1 \
        -c "CREATE DATABASE \"${db}\";" >/dev/null
done

echo
echo "Bancos recriados: $(echo "$databases" | tr '\n' ' ')"
echo "Na próxima subida:"
echo "  - cada serviço Spring aplica src/main/resources/db/migration/V1__init.sql via Flyway;"
echo "  - o fitness aplica config/migrations/0001_init.sql no boot."
