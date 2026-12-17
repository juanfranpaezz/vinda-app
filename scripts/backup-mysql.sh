#!/usr/bin/env bash
# Backup MySQL (VINDA) — pensado para ejecutar DENTRO del contenedor mysql:8.0
# Requiere: DB_PASSWORD (usuario app por defecto vinda). Opcional: BACKUP_DIR, DB_HOST, DB_PORT, DB_USER, DB_NAME

set -euo pipefail

BACKUP_DIR="${BACKUP_DIR:-/backups}"
DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-3306}"
# En contenedor oficial MySQL suelen existir MYSQL_USER / MYSQL_PASSWORD / MYSQL_DATABASE
DB_USER="${DB_USER:-${MYSQL_USER:-vinda}}"
DB_NAME="${DB_NAME:-${MYSQL_DATABASE:-vinda_db}}"
DB_PASSWORD="${DB_PASSWORD:-${MYSQL_PASSWORD:-}}"

if [[ -z "${DB_PASSWORD}" ]]; then
  echo "ERROR: DB_PASSWORD no configurada" >&2
  exit 1
fi

mkdir -p "${BACKUP_DIR}"

stamp="$(date +%Y-%m-%d_%H%M%S)"
out="${BACKUP_DIR}/vinda_backup_${stamp}.sql.gz"

echo "[$(date '+%Y-%m-%d %H:%M:%S')] Iniciando mysqldump -> ${out}"

tmpcfg="$(mktemp)"
chmod 600 "${tmpcfg}"
trap 'rm -f "${tmpcfg}"' EXIT

{
  echo "[client]"
  echo "host=${DB_HOST}"
  echo "port=${DB_PORT}"
  echo "user=${DB_USER}"
  echo "password=${DB_PASSWORD}"
} >"${tmpcfg}"

if mysqldump \
  --defaults-extra-file="${tmpcfg}" \
  --single-transaction \
  --routines \
  --triggers \
  --events \
  "${DB_NAME}" | gzip -c >"${out}.partial"; then
  mv "${out}.partial" "${out}"
else
  rm -f "${out}.partial"
  echo "ERROR: mysqldump falló" >&2
  exit 1
fi

echo "[$(date '+%Y-%m-%d %H:%M:%S')] Backup OK: ${out}"

find "${BACKUP_DIR}" -maxdepth 1 -type f -name 'vinda_backup_*.sql.gz' -mtime +14 -delete
echo "[$(date '+%Y-%m-%d %H:%M:%S')] Retención 14 días aplicada en ${BACKUP_DIR}"

exit 0
