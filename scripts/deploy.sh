#!/usr/bin/env bash
# deploy.sh — Script de deploy de producción para VINDA en VPS
# Ubicación en VPS: /home/deploy/deploy.sh
# Uso: bash /home/deploy/deploy.sh
#
# Flujo:
#   1. Backup automático de la BD (pre-deploy)
#   2. Pull de nuevas imágenes Docker
#   3. Restart de containers (Hibernate actualiza schema)
#   4. Verificación de health
#
# Rollback: bash /home/deploy/scripts/restore-db.sh <backup_pre-deploy>

set -euo pipefail

COMPOSE_DIR="${COMPOSE_DIR:-/home/deploy}"
BACKUP_DIR="${BACKUP_DIR:-/home/deploy/backups}"
SCRIPTS_DIR="${SCRIPTS_DIR:-/home/deploy/scripts}"
LOG_FILE="${BACKUP_DIR}/deploy.log"

# ── Logging ──────────────────────────────────────────────────────────────────
log() {
  local msg="[$(date '+%Y-%m-%d %H:%M:%S')] $*"
  echo "${msg}"
  mkdir -p "${BACKUP_DIR}"
  echo "${msg}" >> "${LOG_FILE}"
}

cd "${COMPOSE_DIR}"

log "===== DEPLOY VINDA INICIADO ====="
log "  Usuario: $(whoami) | Host: $(hostname)"

# ── 1. Backup pre-deploy ─────────────────────────────────────────────────────
log "Paso 1/4: Backup pre-deploy..."

ENV_FILE="${COMPOSE_DIR}/.env"
if [[ -f "${ENV_FILE}" ]]; then
  # shellcheck disable=SC2046
  export $(grep -v '^#' "${ENV_FILE}" | grep -v '^\s*$' | xargs)
fi

DB_PASS="${DB_ROOT_PASSWORD:-${DB_PASSWORD:-}}"
DB_CONTAINER="${DB_CONTAINER:-vinda-db}"
DB_NAME="${DB_NAME:-vinda_db}"

if [[ -z "${DB_PASS}" ]]; then
  log "[WARN] Sin credenciales de BD — saltando backup pre-deploy."
elif ! docker ps --format '{{.Names}}' | grep -q "^${DB_CONTAINER}$"; then
  log "[WARN] Container ${DB_CONTAINER} no corre — saltando backup (primera instalación?)."
else
  mkdir -p "${BACKUP_DIR}"
  stamp="$(date +%Y-%m-%d_%H-%M)"
  backup_file="${BACKUP_DIR}/vinda_pre-deploy_${stamp}.sql.gz"
  partial="${backup_file}.partial"

  if docker exec "${DB_CONTAINER}" \
    mysqldump -uroot -p"${DB_PASS}" \
    --single-transaction --routines --triggers --events \
    "${DB_NAME}" | gzip -c > "${partial}"; then
    mv "${partial}" "${backup_file}"
    SIZE=$(du -sh "${backup_file}" | cut -f1)
    log "Backup pre-deploy OK: ${backup_file} (${SIZE})"
  else
    rm -f "${partial}"
    log "[ERROR] Backup pre-deploy falló. Abortando deploy."
    exit 1
  fi

  # Informar cómo hacer rollback si algo sale mal
  log "  Si el deploy falla: bash ${SCRIPTS_DIR}/restore-db.sh ${backup_file}"
fi

# ── 2. Pull de imágenes ──────────────────────────────────────────────────────
log "Paso 2/4: Pulling imágenes..."
docker compose pull
log "Pull OK."

# ── 3. Restart containers ────────────────────────────────────────────────────
log "Paso 3/4: Reiniciando containers..."
docker compose up -d --remove-orphans
log "Containers reiniciados."

# ── 4. Health check ──────────────────────────────────────────────────────────
log "Paso 4/4: Verificando health del backend..."

MAX_WAIT=120
INTERVAL=5
elapsed=0
while [[ ${elapsed} -lt ${MAX_WAIT} ]]; do
  if docker exec vinda-backend wget -q --spider http://127.0.0.1:8080/actuator/health 2>/dev/null; then
    log "Backend healthy despues de ${elapsed}s."
    break
  fi
  sleep ${INTERVAL}
  elapsed=$((elapsed + INTERVAL))
done

if [[ ${elapsed} -ge ${MAX_WAIT} ]]; then
  log "[WARN] Backend no respondio en ${MAX_WAIT}s — revisar logs: docker logs vinda-backend"
fi

# ── Limpieza de imágenes viejas ──────────────────────────────────────────────
log "Limpiando imágenes Docker sin usar..."
docker image prune -f >> "${LOG_FILE}" 2>&1 || true

# ── Rotación de backups de deploy (mantener 7 días) ──────────────────────────
deleted=$(find "${BACKUP_DIR}" -maxdepth 1 -type f -name 'vinda_pre-deploy_*.sql.gz' \
  -mtime +7 -print -delete 2>/dev/null | wc -l)
log "Rotación backups deploy: ${deleted} archivos viejos eliminados."

log "===== DEPLOY COMPLETADO ====="
echo ""
echo "Backups disponibles:"
ls -lh "${BACKUP_DIR}"/vinda_*.sql.gz 2>/dev/null || echo "  (ninguno)"

exit 0
