#!/usr/bin/env bash
# reset-db.sh — Vaciar la base de datos VINDA en el VPS (borra TODOS los datos)
# Uso:   bash /home/deploy/scripts/reset-db.sh
# SSH:   ssh deploy@216.238.120.91 "bash /home/deploy/scripts/reset-db.sh"
#
# Qué hace:
#   1. Hace backup de seguridad en /home/deploy/backups/
#   2. Pide confirmación interactiva (debe escribir CONFIRMO)
#   3. Borra todas las tablas de vinda_db
#   4. Reinicia el backend para que Hibernate recree el schema limpio
#
# Requisitos:
#   - Docker corriendo con containers vinda-db y vinda-backend
#   - /home/deploy/.env con DB_ROOT_PASSWORD
#
# ADVERTENCIA: BORRA TODOS LOS DATOS. Irreversible salvo el backup generado.

set -euo pipefail

# ── Configuración ────────────────────────────────────────────────────────────
COMPOSE_DIR="${COMPOSE_DIR:-/home/deploy}"
BACKUP_DIR="${BACKUP_DIR:-/home/deploy/backups}"
DB_CONTAINER="${DB_CONTAINER:-vinda-db}"
BACKEND_CONTAINER="${BACKEND_CONTAINER:-vinda-backend}"
DB_NAME="${DB_NAME:-vinda_db}"
LOG_FILE="${BACKUP_DIR}/reset.log"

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

# ── Función de log ───────────────────────────────────────────────────────────
log() {
  local msg="[$(date '+%Y-%m-%d %H:%M:%S')] $*"
  echo "${msg}"
  mkdir -p "${BACKUP_DIR}"
  echo "${msg}" >> "${LOG_FILE}"
}

# ── Verificar containers ─────────────────────────────────────────────────────
if ! docker ps --format '{{.Names}}' | grep -q "^${DB_CONTAINER}$"; then
  echo "[ERROR] Container '${DB_CONTAINER}' no está corriendo." >&2
  exit 1
fi

# ── Aviso ────────────────────────────────────────────────────────────────────
echo ""
echo "========================================================"
echo "  RESET DE BASE DE DATOS — VINDA"
echo "========================================================"
echo "  Base de datos: ${DB_NAME}"
echo "  Container:     ${DB_CONTAINER}"
echo ""
echo "  Esto BORRA TODOS los datos (users, companies, appointments,"
echo "  professionals, services, payments, everything)."
echo ""
echo "  Un backup automático se guardará ANTES de borrar."
echo "  El backend se reiniciará para que Hibernate recree el schema."
echo "========================================================"
echo ""

# Contar tablas actuales para informar
TABLE_COUNT=$(docker exec "${DB_CONTAINER}" \
  mysql -u"${DB_USER_BACKUP}" -p"${DB_PASS}" -sN \
  -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='${DB_NAME}';" 2>/dev/null || echo "?")
echo "  Tablas actuales en ${DB_NAME}: ${TABLE_COUNT}"
echo ""

read -r -p "Escribí CONFIRMO para continuar: " resp
if [[ "${resp}" != "CONFIRMO" ]]; then
  echo "Cancelado. No se modificó nada."
  exit 0
fi

log "Reset iniciado por $(whoami) desde $(hostname)"

# ── 1. Backup de seguridad ───────────────────────────────────────────────────
log "Paso 1/4: Haciendo backup de seguridad..."
mkdir -p "${BACKUP_DIR}"
stamp="$(date +%Y-%m-%d_%H-%M)"
backup_file="${BACKUP_DIR}/vinda_pre-reset_${stamp}.sql.gz"
partial="${backup_file}.partial"

if docker exec "${DB_CONTAINER}" \
  mysqldump \
    -u"${DB_USER_BACKUP}" \
    -p"${DB_PASS}" \
    --single-transaction \
    --routines \
    --triggers \
    --events \
    "${DB_NAME}" | gzip -c > "${partial}"; then
  mv "${partial}" "${backup_file}"
  SIZE=$(du -sh "${backup_file}" | cut -f1)
  log "Backup guardado: ${backup_file} (${SIZE})"
else
  rm -f "${partial}"
  log "[ERROR] Backup falló. Abortando por seguridad."
  exit 1
fi

# ── 2. Detener backend ───────────────────────────────────────────────────────
log "Paso 2/4: Deteniendo backend..."
BACKEND_WAS_UP=false
if docker ps --format '{{.Names}}' | grep -q "^${BACKEND_CONTAINER}$"; then
  docker stop "${BACKEND_CONTAINER}"
  BACKEND_WAS_UP=true
  log "Backend detenido."
else
  log "Backend ya estaba detenido."
fi

# ── 3. Borrar todas las tablas ───────────────────────────────────────────────
log "Paso 3/4: Borrando todas las tablas de ${DB_NAME}..."

# Deshabilitar FK checks, generar DROP TABLE para todas las tablas, ejecutar
docker exec "${DB_CONTAINER}" \
  mysql -u"${DB_USER_BACKUP}" -p"${DB_PASS}" "${DB_NAME}" <<'SQL'
SET FOREIGN_KEY_CHECKS = 0;
SET GROUP_CONCAT_MAX_LEN = 1000000;

SET @tables = NULL;
SELECT GROUP_CONCAT('`', table_name, '`') INTO @tables
  FROM information_schema.tables
  WHERE table_schema = DATABASE();

SET @stmt = IFNULL(CONCAT('DROP TABLE IF EXISTS ', @tables), 'SELECT 1');
PREPARE stmt FROM @stmt;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET FOREIGN_KEY_CHECKS = 1;
SQL

log "Todas las tablas eliminadas."

# ── 4. Reiniciar backend (Hibernate recrea el schema) ────────────────────────
log "Paso 4/4: Reiniciando backend (Hibernate recreará el schema)..."
# LECCIÓN 2026-05-11 (DEBUG_ENUM_ROLE_USER_ACCOUNTS_2026-05-11.md):
# `docker start` arranca el container EXISTENTE sin rebuild — si el container
# tiene una imagen pre-deploy con JAR viejo, Hibernate recrea el schema con el
# código anterior. `docker compose up -d` respeta la imagen actual del compose
# (post-rebuild), garantizando que el schema se crea con el JAR correcto.
# Se extrae el nombre del servicio quitando el prefijo "vinda-" del container name.
BACKEND_SERVICE="${BACKEND_CONTAINER#vinda-}"
if [[ "${BACKEND_WAS_UP}" == "true" ]]; then
  cd "${COMPOSE_DIR}" && docker compose up -d "${BACKEND_SERVICE}"
  log "Backend iniciado con docker compose (usa imagen actual). Esperá ~60s a que Hibernate inicialice el schema."
else
  log "Backend estaba detenido — iniciándolo con docker compose para garantizar imagen correcta..."
  cd "${COMPOSE_DIR}" && docker compose up -d "${BACKEND_SERVICE}" || log "[WARN] No se pudo iniciar el backend automáticamente."
fi

echo ""
log "===== RESET COMPLETADO ====="
log "  DB vaciada:     ${DB_NAME}"
log "  Backup previo:  ${backup_file}"
log "  Log completo:   ${LOG_FILE}"
echo ""
echo "Si querés restaurar los datos:"
echo "  bash /home/deploy/scripts/restore-db.sh ${backup_file}"
echo ""

exit 0
