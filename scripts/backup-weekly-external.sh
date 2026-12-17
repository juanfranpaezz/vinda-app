#!/usr/bin/env bash
# Copia el backup .sql.gz más reciente a un directorio externo (host / NAS / otro disco).
# Pensado para cron semanal en el VPS (fuera del contenedor MySQL).

set -euo pipefail

BACKUP_DIR="${BACKUP_DIR:-./backups}"
EXTERNAL_BACKUP_DIR="${EXTERNAL_BACKUP_DIR:-}"

if [[ -z "${EXTERNAL_BACKUP_DIR}" ]]; then
  echo "[WARN] EXTERNAL_BACKUP_DIR no definida; omitiendo copia externa."
  exit 0
fi

if [[ ! -d "${EXTERNAL_BACKUP_DIR}" ]]; then
  echo "[WARN] EXTERNAL_BACKUP_DIR (${EXTERNAL_BACKUP_DIR}) no existe; omitiendo copia externa."
  exit 0
fi

# GNU find (VPS Linux): archivo más reciente por mtime
latest="$(
  find "${BACKUP_DIR}" -maxdepth 1 -type f -name 'vinda_backup_*.sql.gz' -printf '%T@ %p\n' 2>/dev/null |
    sort -n |
    tail -1 |
    cut -d' ' -f2-
)"
if [[ -z "${latest}" ]]; then
  echo "[WARN] No hay vinda_backup_*.sql.gz en ${BACKUP_DIR}"
  exit 0
fi

cp -a "${latest}" "${EXTERNAL_BACKUP_DIR}/"
echo "[OK] Copiado ${latest} -> ${EXTERNAL_BACKUP_DIR}/"
exit 0
