#!/usr/bin/env bash
# restore-db.sh — Restaurar un backup de MySQL VINDA desde el HOST del VPS
# Uso:   bash /home/deploy/scripts/restore-db.sh /home/deploy/backups/vinda_2026-03-31_12-00.sql.gz
#
# ADVERTENCIA: Este script REEMPLAZA todos los datos actuales con el backup.
#              Hace un backup del estado actual ANTES de restaurar.

set -euo pipefail

# ── Configuración ────────────────────────────────────────────────────────────
COMPOSE_DIR="${COMPOSE_DIR:-/home/deploy}"
BACKUP_DIR="${BACKUP_DIR:-/home/deploy/backups}"
DB_CONTAINER="${DB_CONTAINER:-vinda-db}"
BACKEND_CONTAINER="${BACKEND_CONTAINER:-vinda-backend}"
DB_NAME="${DB_NAME:-vinda_db}"

# Cargar credenciales desde .env
ENV_FILE="${COMPOSE_DIR}/.env"
if [[ -f "${ENV_FILE}" ]]; then
  # shellcheck disable=SC2046
  export $(grep -v '^#' "${ENV_FILE}" | grep -v '^\s*$' | xargs)
fi

DB_PASS="${DB_ROOT_PASSWORD:-${DB_PASSWORD:-}}"
DB_USER_BACKUP="${DB_USER_BACKUP:-root}"

if [[ -z "${DB_PASS}" ]]; then
  echo "[ERROR] DB_ROOT_PASSWORD o DB_PASSWORD no encontrada en ${ENV_FILE}" >&2
  exit 1
fi

# ── Argumento: archivo a restaurar ──────────────────────────────────────────
BACKUP_FILE="${1:-}"
if [[ -z "${BACKUP_FILE}" ]]; then
  echo "Uso: bash restore-db.sh <archivo.sql.gz>" >&2
  echo ""
  echo "Backups disponibles:"
  ls -lh "${BACKUP_DIR}"/vinda_*.sql.gz 2>/dev/null || echo "  (ninguno en ${BACKUP_DIR})"
  exit 1
fi

if [[ ! -f "${BACKUP_FILE}" ]]; then
  echo "[ERROR] Archivo no encontrado: ${BACKUP_FILE}" >&2
  exit 1
fi

# ── Verificar containers ─────────────────────────────────────────────────────
if ! docker ps --format '{{.Names}}' | grep -q "^${DB_CONTAINER}$"; then
  echo "[ERROR] Container '${DB_CONTAINER}' no está corriendo." >&2
  exit 1
fi

# ── Confirmación ─────────────────────────────────────────────────────────────
echo ""
echo "========================================================"
echo "  RESTAURAR BASE DE DATOS — VINDA"
echo "========================================================"
echo "  Archivo a restaurar: ${BACKUP_FILE}"
echo "  Base de datos:       ${DB_NAME}"
echo "  Container:           ${DB_CONTAINER}"
echo ""
echo "  ADVERTENCIA: Esto REEMPLAZA todos los datos actuales."
echo "  Un backup previo se guardará automáticamente."
echo "========================================================"
echo ""
read -r -p "Escribí CONFIRMO para continuar: " resp
if [[ "${resp}" != "CONFIRMO" ]]; then
  echo "Cancelado."
  exit 0
fi

# ── Backup de seguridad ANTES de restaurar ───────────────────────────────────
echo ""
echo "[$(date '+%Y-%m-%d %H:%M:%S')] Haciendo backup de seguridad antes de restaurar..."
mkdir -p "${BACKUP_DIR}"
pre_stamp="$(date +%Y-%m-%d_%H-%M)"
pre_backup="${BACKUP_DIR}/vinda_pre-restore_${pre_stamp}.sql.gz"

if docker exec "${DB_CONTAINER}" \
  mysqldump \
    -u"${DB_USER_BACKUP}" \
    -p"${DB_PASS}" \
    --single-transaction \
    "${DB_NAME}" | gzip -c > "${pre_backup}"; then
  echo "[$(date '+%Y-%m-%d %H:%M:%S')] Backup previo guardado: ${pre_backup}"
else
  echo "[ERROR] No se pudo hacer backup previo. Abortando por seguridad." >&2
  exit 1
fi

# ── Detener backend para evitar escrituras durante restauración ──────────────
BACKEND_WAS_UP=false
if docker ps --format '{{.Names}}' | grep -q "^${BACKEND_CONTAINER}$"; then
  echo "[$(date '+%Y-%m-%d %H:%M:%S')] Deteniendo backend durante restauración..."
  docker stop "${BACKEND_CONTAINER}"
  BACKEND_WAS_UP=true
fi

# ── Restaurar ────────────────────────────────────────────────────────────────
echo "[$(date '+%Y-%m-%d %H:%M:%S')] Restaurando ${BACKUP_FILE}..."

# Primero, drop y recrear la base para limpiar estado
docker exec "${DB_CONTAINER}" \
  mysql -u"${DB_USER_BACKUP}" -p"${DB_PASS}" \
  -e "DROP DATABASE IF EXISTS \`${DB_NAME}\`; CREATE DATABASE \`${DB_NAME}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"

# Restaurar el dump
if zcat "${BACKUP_FILE}" | docker exec -i "${DB_CONTAINER}" \
  mysql -u"${DB_USER_BACKUP}" -p"${DB_PASS}" "${DB_NAME}"; then
  echo "[$(date '+%Y-%m-%d %H:%M:%S')] Restauración OK."
else
  echo "[ERROR] La restauración falló. Intentando restaurar el backup previo..." >&2
  zcat "${pre_backup}" | docker exec -i "${DB_CONTAINER}" \
    mysql -u"${DB_USER_BACKUP}" -p"${DB_PASS}" "${DB_NAME}" || true
  echo "[ERROR] Revisar el estado de la BD manualmente." >&2
fi

# ── Reiniciar backend si estaba corriendo ────────────────────────────────────
if [[ "${BACKEND_WAS_UP}" == "true" ]]; then
  echo "[$(date '+%Y-%m-%d %H:%M:%S')] Reiniciando backend..."
  docker start "${BACKEND_CONTAINER}"
  echo "[$(date '+%Y-%m-%d %H:%M:%S')] Backend iniciado. Hibernate recreará el schema si es necesario."
fi

echo ""
echo "[$(date '+%Y-%m-%d %H:%M:%S')] Restauración completada."
echo "  Backup previo conservado en: ${pre_backup}"
exit 0
