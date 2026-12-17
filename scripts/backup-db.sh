#!/usr/bin/env bash
# backup-db.sh — Daily MySQL backup for VINDA from the VPS host (outside the container)
#
# Usage:
#   bash /home/deploy/scripts/backup-db.sh            # full dump
#   bash /home/deploy/scripts/backup-db.sh --test     # connectivity check only, no dump
#
# Cron (3am every day):
#   0 3 * * * PATH=$PATH:/home/deploy/.local/bin bash /home/deploy/scripts/backup-db.sh >> /home/deploy/backups/backup.log 2>&1
#
# Requires:
#   - Docker running with container "vinda-db"
#   - /home/deploy/Vinda_new/.env with DB_ROOT_PASSWORD (or DB_PASSWORD as fallback)
#   - /home/deploy/backups/ dir (auto-created)
#   - b2 CLI at /home/deploy/.local/bin/b2 for off-site upload (optional, degrades gracefully)
#   - /home/deploy/backups/.git for GitHub push (optional, degrades gracefully)
#
# Exit codes:
#   0  — OK (dump + off-site upload successful, or --test OK)
#   1  — Critical error (container not running, missing credentials, dump failed)
#   2  — Dump OK but off-site upload/push failed (local backup still available)
#
# Security note: password passed via -p flag (shows mysqldump warning) because
# docker exec does not support MYSQL_PWD env var injection cleanly in pipe mode.

set -euo pipefail

# ── Test mode flag ────────────────────────────────────────────────────────────
TEST_MODE=false
if [[ "${1:-}" == "--test" ]]; then
  TEST_MODE=true
fi

# ── Configuration ─────────────────────────────────────────────────────────────
COMPOSE_DIR="${COMPOSE_DIR:-/home/deploy/Vinda_new}"
BACKUP_DIR="${BACKUP_DIR:-/home/deploy/backups}"
DB_CONTAINER="${DB_CONTAINER:-vinda-db}"
DB_NAME="${DB_NAME:-vinda_db}"
# 30-day retention: enough coverage for monthly billing cycles and rollbacks
RETENTION_DAYS="${RETENTION_DAYS:-30}"
B2_BUCKET="${B2_BUCKET:-vinda-db-backups}"

# ── Logging helpers ───────────────────────────────────────────────────────────
log() {
  echo "[$(date '+%Y-%m-%d %H:%M:%S')] $*"
}

log_warn() {
  echo "[$(date '+%Y-%m-%d %H:%M:%S')] [WARN] $*" >&2
}

log_error() {
  echo "[$(date '+%Y-%m-%d %H:%M:%S')] [ERROR] $*" >&2
}

# ── Load credentials from deploy .env ─────────────────────────────────────────
ENV_FILE="${COMPOSE_DIR}/.env"
if [[ -f "${ENV_FILE}" ]]; then
  # shellcheck disable=SC2046
  export $(grep -v '^#' "${ENV_FILE}" | grep -v '^\s*$' | xargs)
else
  log_warn ".env not found at ${ENV_FILE} — using shell environment variables"
fi

# Prefer root password for full dump; fallback to app user password
DB_PASS="${DB_ROOT_PASSWORD:-${DB_PASSWORD:-}}"
DB_USER_BACKUP="${DB_USER_BACKUP:-root}"

if [[ -z "${DB_PASS}" ]]; then
  log_error "DB_ROOT_PASSWORD or DB_PASSWORD not found. Check ${ENV_FILE}"
  exit 1
fi

# ── Verify container is running ────────────────────────────────────────────────
if ! docker ps --format '{{.Names}}' | grep -q "^${DB_CONTAINER}$"; then
  log_error "Container '${DB_CONTAINER}' is not running. Aborting."
  exit 1
fi

# ── Test mode: connectivity check without dump ─────────────────────────────────
if [[ "${TEST_MODE}" == "true" ]]; then
  log "[TEST] Checking connectivity with ${DB_CONTAINER}..."
  if docker exec "${DB_CONTAINER}" \
    mysqladmin -u"${DB_USER_BACKUP}" -p"${DB_PASS}" ping --silent 2>/dev/null; then
    log "[TEST] OK — container responds, credentials valid."
    exit 0
  else
    log_error "[TEST] FAIL — container unreachable or invalid credentials."
    exit 1
  fi
fi

# ── Create backup directory ────────────────────────────────────────────────────
mkdir -p "${BACKUP_DIR}"

# ── Run mysqldump ──────────────────────────────────────────────────────────────
stamp="$(date +%Y-%m-%d_%H-%M)"
filename="vinda_${stamp}.sql.gz"
out="${BACKUP_DIR}/${filename}"
# Write to .partial first; rename on success to prevent corrupt backups at rest
partial="${out}.partial"

log "Starting backup -> ${out}"

if docker exec "${DB_CONTAINER}" \
  mysqldump \
    -u"${DB_USER_BACKUP}" \
    -p"${DB_PASS}" \
    --single-transaction \
    --routines \
    --triggers \
    --events \
    "${DB_NAME}" | gzip -c > "${partial}"; then
  mv "${partial}" "${out}"
  SIZE=$(du -sh "${out}" | cut -f1)
  log "Backup OK: ${out} (${SIZE})"
else
  rm -f "${partial}"
  log_error "mysqldump failed. Aborting."
  exit 1
fi

# ── Local rotation: delete backups older than RETENTION_DAYS ──────────────────
# Prevents disk exhaustion; 30-day window covers monthly billing rollbacks
deleted=$(find "${BACKUP_DIR}" -maxdepth 1 -type f -name 'vinda_*.sql.gz' \
  -mtime "+${RETENTION_DAYS}" -print -delete | wc -l)
log "Retention ${RETENTION_DAYS}d applied (${deleted} files deleted)"

# ── Upload to Backblaze B2 (if b2 CLI available) ──────────────────────────────
# b2 installed at /home/deploy/.local/bin/b2; cron must use PATH=$PATH:/home/deploy/.local/bin
OFFSITE_OK=false
if command -v b2 &>/dev/null; then
  log "Uploading to B2 bucket '${B2_BUCKET}'..."
  if b2 file upload "${B2_BUCKET}" "${out}" "backups/${filename}" --quiet 2>/dev/null; then
    log "B2 upload OK"
    OFFSITE_OK=true
  else
    log_warn "B2 upload failed — local backup available. Check B2 credentials."
  fi
else
  log_warn "b2 CLI not found in PATH. Install: pip install b2 (then add ~/.local/bin to PATH)"
fi

# ── Push to GitHub (if backups dir is a git repo) ─────────────────────────────
# /home/deploy/backups/.git is initialized as a secondary off-site copy
if [[ -d "${BACKUP_DIR}/.git" ]]; then
  log "Pushing to GitHub..."
  cd "${BACKUP_DIR}"
  git add vinda_*.sql.gz 2>/dev/null
  if git diff --cached --quiet 2>/dev/null; then
    log "GitHub: no new changes (file already exists)"
    OFFSITE_OK=true
  else
    # Use dedicated backup SSH key if available; fallback to default
    GIT_SSH_KEY="${GIT_SSH_KEY:-${HOME}/.ssh/id_backup}"
    GIT_SSH_COMMAND="ssh -i ${GIT_SSH_KEY} -o StrictHostKeyChecking=no -o BatchMode=yes"
    if GIT_SSH_COMMAND="${GIT_SSH_COMMAND}" git commit -m "backup ${stamp}" --quiet 2>/dev/null && \
       GIT_SSH_COMMAND="${GIT_SSH_COMMAND}" git push --quiet 2>/dev/null; then
      log "Push GitHub OK"
      OFFSITE_OK=true
    else
      log_warn "GitHub push failed — local + B2 backup available. Check SSH key: ${GIT_SSH_KEY}"
    fi
  fi
else
  log "Git not initialized in ${BACKUP_DIR} — skipping GitHub push."
  # Not an error if only B2 is configured
  OFFSITE_OK=true
fi

# ── List current local backups ─────────────────────────────────────────────────
log "--- Local backups in ${BACKUP_DIR} ---"
ls -lh "${BACKUP_DIR}"/vinda_*.sql.gz 2>/dev/null || log "(none)"

# ── Exit code ─────────────────────────────────────────────────────────────────
if [[ "${OFFSITE_OK}" == "true" ]]; then
  log "Backup completed successfully."
  exit 0
else
  log_warn "Local backup OK but all off-site destinations failed. Exit 2."
  exit 2
fi
