#!/usr/bin/env bash
# =============================================================================
# VINDA — Automated MySQL Backup to GitHub
# =============================================================================
# Runs mysqldump, compresses output, commits to a private GitHub repo,
# and prunes backups older than 30 days.
#
# Prerequisites (see .planning/VPS_BACKUP_SETUP.md for full setup guide):
#   - git configured with a GitHub PAT (push access to vinda-sql-backup repo)
#   - /home/deploy/.env with DB_USERNAME, DB_PASSWORD, DB_NAME (optional override)
#   - BACKUP_REPO_DIR set below or as an environment variable
#
# Cron usage: 0 3 * * * /home/deploy/backup-sql.sh >> /var/log/vinda-backup.log 2>&1
# =============================================================================

set -euo pipefail

# ---------------------------------------------------------------------------
# Configuration
# ---------------------------------------------------------------------------
ENV_FILE="/home/deploy/.env"
BACKUP_REPO_DIR="${BACKUP_REPO_DIR:-/home/deploy/vinda-sql-backup}"
DB_NAME="${DB_NAME:-vinda}"
RETENTION_DAYS=30
LOG_PREFIX="[VINDA-BACKUP]"
TIMESTAMP=$(date +"%Y-%m-%d_%H-%M-%S")
BACKUP_FILENAME="vinda_${TIMESTAMP}.sql.gz"
BACKUP_PATH="${BACKUP_REPO_DIR}/backups/${BACKUP_FILENAME}"

# ---------------------------------------------------------------------------
# Logging helpers
# ---------------------------------------------------------------------------
log_info()  { echo "${LOG_PREFIX} [INFO]  $(date '+%Y-%m-%d %H:%M:%S') — $*"; }
log_error() { echo "${LOG_PREFIX} [ERROR] $(date '+%Y-%m-%d %H:%M:%S') — $*" >&2; }
log_ok()    { echo "${LOG_PREFIX} [OK]    $(date '+%Y-%m-%d %H:%M:%S') — $*"; }

# ---------------------------------------------------------------------------
# Load credentials from .env
# ---------------------------------------------------------------------------
if [[ ! -f "${ENV_FILE}" ]]; then
  log_error "Env file not found: ${ENV_FILE}"
  exit 1
fi

# Source only DB_* variables (avoid polluting environment with unrelated vars)
# shellcheck disable=SC1090
DB_USERNAME=$(grep -E '^DB_USERNAME=' "${ENV_FILE}" | cut -d '=' -f2- | tr -d '"'"'" | tr -d '\r')
DB_PASSWORD=$(grep -E '^DB_PASSWORD=' "${ENV_FILE}" | cut -d '=' -f2- | tr -d '"'"'" | tr -d '\r')

if [[ -z "${DB_USERNAME}" || -z "${DB_PASSWORD}" ]]; then
  log_error "DB_USERNAME or DB_PASSWORD not found in ${ENV_FILE}"
  exit 1
fi

log_info "Starting backup — database: ${DB_NAME} — file: ${BACKUP_FILENAME}"

# ---------------------------------------------------------------------------
# Sanity checks
# ---------------------------------------------------------------------------
if [[ ! -d "${BACKUP_REPO_DIR}" ]]; then
  log_error "Backup repo directory not found: ${BACKUP_REPO_DIR}. Run setup first."
  exit 1
fi

if [[ ! -d "${BACKUP_REPO_DIR}/.git" ]]; then
  log_error "${BACKUP_REPO_DIR} is not a git repository. Run setup first."
  exit 1
fi

mkdir -p "${BACKUP_REPO_DIR}/backups"

# ---------------------------------------------------------------------------
# Run mysqldump
# ---------------------------------------------------------------------------
log_info "Running mysqldump..."

# Write password via env var to avoid exposing it in process list
MYSQL_PWD="${DB_PASSWORD}" mysqldump \
  --user="${DB_USERNAME}" \
  --host=127.0.0.1 \
  --port=3306 \
  --single-transaction \
  --routines \
  --triggers \
  --events \
  --hex-blob \
  --set-gtid-purged=OFF \
  "${DB_NAME}" \
  | gzip -9 > "${BACKUP_PATH}"

DUMP_EXIT=${PIPESTATUS[0]}
GZIP_EXIT=${PIPESTATUS[1]}

if [[ ${DUMP_EXIT} -ne 0 ]]; then
  log_error "mysqldump failed with exit code ${DUMP_EXIT}"
  rm -f "${BACKUP_PATH}"
  exit 1
fi

if [[ ${GZIP_EXIT} -ne 0 ]]; then
  log_error "gzip failed with exit code ${GZIP_EXIT}"
  rm -f "${BACKUP_PATH}"
  exit 1
fi

BACKUP_SIZE=$(du -sh "${BACKUP_PATH}" | cut -f1)
log_ok "Dump created: ${BACKUP_PATH} (${BACKUP_SIZE})"

# ---------------------------------------------------------------------------
# Prune backups older than RETENTION_DAYS
# ---------------------------------------------------------------------------
log_info "Pruning backups older than ${RETENTION_DAYS} days..."

PRUNED=0
while IFS= read -r old_file; do
  rm -f "${old_file}"
  log_info "Pruned: $(basename "${old_file}")"
  ((PRUNED++)) || true
done < <(find "${BACKUP_REPO_DIR}/backups" -name "vinda_*.sql.gz" -mtime +${RETENTION_DAYS})

if [[ ${PRUNED} -gt 0 ]]; then
  log_ok "Pruned ${PRUNED} old backup(s)"
else
  log_info "No old backups to prune"
fi

# ---------------------------------------------------------------------------
# Commit and push to GitHub
# ---------------------------------------------------------------------------
log_info "Committing and pushing to GitHub..."

cd "${BACKUP_REPO_DIR}"

git add backups/
git commit -m "backup: ${BACKUP_FILENAME} (${BACKUP_SIZE})" \
  --author="VINDA Backup Bot <backup@vinda.app>"

if git push origin main; then
  log_ok "Backup pushed to GitHub successfully"
else
  log_error "git push failed — backup file is on disk but NOT in GitHub"
  exit 1
fi

log_ok "Backup complete: ${BACKUP_FILENAME}"
