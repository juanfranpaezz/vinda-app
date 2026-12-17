#!/usr/bin/env bash
# =============================================================================
# local-deploy.sh — Local deploy script for VINDA
# =============================================================================
#
# USAGE:
#   bash scripts/local-deploy.sh              # Full deploy (backend + frontend)
#   bash scripts/local-deploy.sh all          # Same as above
#   bash scripts/local-deploy.sh backend      # Backend only
#   bash scripts/local-deploy.sh frontend     # Frontend only
#
# WHAT IT DOES:
#   1. Checks SSH connectivity to the VPS
#   2. Creates a tarball of the source code (excluding build artifacts, deps, etc.)
#   3. SCPs the tarball to /tmp/ on the VPS
#   4. SSHs to extract the code and run docker compose build + up
#   5. Shows container status and cleans up the local temp file
#
# REQUIREMENTS:
#   - SSH key-based auth configured for deploy@216.238.120.91
#   - .env file must already exist on the VPS at /home/deploy/Vinda_new/.env
#
# =============================================================================

set -euo pipefail

# ── Config ────────────────────────────────────────────────────────────────────
VPS_USER="deploy"
VPS_HOST="216.238.120.91"
VPS_APP_DIR="/home/deploy/Vinda_new"
SSH_TARGET="${VPS_USER}@${VPS_HOST}"
TIMESTAMP="$(date +%Y%m%d_%H%M%S)"
LOCAL_TMP="/tmp/vinda_deploy_${TIMESTAMP}.tar.gz"
VPS_TMP="/tmp/vinda_deploy_${TIMESTAMP}.tar.gz"

# ── Color output ──────────────────────────────────────────────────────────────
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
CYAN='\033[0;36m'
BOLD='\033[1m'
RESET='\033[0m'

info()    { echo -e "${CYAN}[INFO]${RESET}  $*"; }
success() { echo -e "${GREEN}[OK]${RESET}    $*"; }
warn()    { echo -e "${YELLOW}[WARN]${RESET}  $*"; }
error()   { echo -e "${RED}[ERROR]${RESET} $*" >&2; }
header()  { echo -e "\n${BOLD}${CYAN}══ $* ══${RESET}"; }

# ── Argument parsing ──────────────────────────────────────────────────────────
TARGET="${1:-all}"

case "${TARGET}" in
  all|backend|frontend)
    ;;
  *)
    error "Invalid argument: '${TARGET}'"
    echo "Usage: bash scripts/local-deploy.sh [all|backend|frontend]"
    exit 1
    ;;
esac

# ── Timing ────────────────────────────────────────────────────────────────────
START_TIME="$(date +%s)"

elapsed_seconds() {
  local now
  now="$(date +%s)"
  echo $((now - START_TIME))
}

# ── Cleanup on exit ───────────────────────────────────────────────────────────
cleanup() {
  if [[ -f "${LOCAL_TMP}" ]]; then
    rm -f "${LOCAL_TMP}"
    info "Local temp file cleaned up."
  fi
}
trap cleanup EXIT

# ── Find project root (script lives in scripts/) ──────────────────────────────
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

header "VINDA Deploy — target: ${TARGET}"
info "Project root : ${PROJECT_ROOT}"
info "VPS          : ${SSH_TARGET}:${VPS_APP_DIR}"
info "Local tmp    : ${LOCAL_TMP}"
echo ""

# ── Step 1: Check SSH connectivity ────────────────────────────────────────────
header "Step 1/5: Checking SSH connectivity"
if ! ssh -o ConnectTimeout=5 -o BatchMode=yes "${SSH_TARGET}" "echo ok" >/dev/null 2>&1; then
  error "Cannot reach ${SSH_TARGET} (timeout 5s)."
  error "Check: VPN, SSH keys, VPS status."
  exit 1
fi
success "SSH connection OK."

# ── Step 2: Create tarball ────────────────────────────────────────────────────
header "Step 2/5: Creating tarball"
info "Packing source code (excluding build artifacts)..."

cd "${PROJECT_ROOT}"

# Decide which dirs to include based on target
case "${TARGET}" in
  backend)
    INCLUDE_DIRS="backend docker-compose.yml Caddyfile"
    ;;
  frontend)
    INCLUDE_DIRS="frontend docker-compose.yml Caddyfile"
    ;;
  all)
    INCLUDE_DIRS="backend frontend docker-compose.yml Caddyfile"
    ;;
esac

tar czf "${LOCAL_TMP}" \
  --exclude="*/node_modules" \
  --exclude="*/.git" \
  --exclude="*/target" \
  --exclude="*/.gradle" \
  --exclude="*/build" \
  --exclude="*/dist" \
  --exclude="*/__pycache__" \
  --exclude="*/.env" \
  --exclude="*/.env.*" \
  --exclude="*/mobile" \
  --exclude="*/trader2" \
  --exclude="*/.planning" \
  --exclude="*/e2e" \
  --exclude="*/.cursor" \
  --exclude="*/.claude" \
  ${INCLUDE_DIRS}

TARBALL_SIZE="$(du -sh "${LOCAL_TMP}" | cut -f1)"
success "Tarball created: ${LOCAL_TMP} (${TARBALL_SIZE})"

# ── Step 3: SCP to VPS ────────────────────────────────────────────────────────
header "Step 3/5: Uploading to VPS"
info "Uploading ${TARBALL_SIZE} to ${SSH_TARGET}:${VPS_TMP} ..."

scp "${LOCAL_TMP}" "${SSH_TARGET}:${VPS_TMP}"
success "Upload complete."

# ── Step 4: Extract + build on VPS ───────────────────────────────────────────
header "Step 4/5: Deploying on VPS"
info "Extracting + running docker compose build (target: ${TARGET}) ..."

# Build the docker compose commands based on target.
# SEQUENTIAL builds are mandatory on the VPS (2GB RAM): running backend + frontend
# simultaneously causes heavy swap and OOM kills. Build one at a time.
#
# W34 (2026-04-24): Zero-downtime deploy pattern:
#   --wait on backend: blocks until healthcheck is HEALTHY before proceeding.
#   Spring Boot takes 2-3min cold start on VPS 2GB — without --wait, Caddy receives
#   requests while backend is still booting → 502s. With --wait, the script blocks
#   here until backend is UP, then caddy restart picks up the healthy container.
#   VPS Compose v5.1.0 supports --wait (available since v2.14+).
#   Blue-green NOT viable: VPS 2GB has no margin for 2 simultaneous backend instances.
case "${TARGET}" in
  backend)
    # --no-cache: forces a full rebuild so Docker doesn't reuse stale layers when
    # .java files change but their mtime in the tarball matches a prior build.
    # tar preserves original git-checkout mtimes, so Docker layer heuristic sees
    # "same mtime → same content" and skips the compile step. --no-cache bypasses this.
    COMPOSE_BUILD_CMD_1="docker compose build --no-cache backend"
    COMPOSE_BUILD_CMD_2=""  # no second build needed
    # --wait: block until backend healthcheck is HEALTHY (up to start_period=300s + retries=10)
    # --no-deps: don't recreate db/caddy; we only want the backend container replaced
    COMPOSE_UP_CMD="docker compose up -d --wait --no-deps backend"
    ;;
  frontend)
    COMPOSE_BUILD_CMD_1="docker compose build frontend"
    COMPOSE_BUILD_CMD_2=""
    # frontend + caddy: frontend is nginx (fast start), no --wait needed here
    COMPOSE_UP_CMD="docker compose up -d --no-deps frontend caddy"
    ;;
  all)
    # Sequential: backend first (JVM compile is the heaviest), then frontend.
    # --no-cache on backend: same mtime-stale-layer issue as TARGET=backend above.
    # Frontend uses vite/node layers that DO invalidate correctly via package-lock.json
    # content hash — no --no-cache needed there (would just waste 2-3 min).
    # --wait on full stack: blocks until ALL services with healthchecks are healthy.
    COMPOSE_BUILD_CMD_1="docker compose build --no-cache backend"
    COMPOSE_BUILD_CMD_2="docker compose build frontend"
    COMPOSE_UP_CMD="docker compose up -d --wait --remove-orphans"
    ;;
esac

# Quoting obligatorio: las variables CMD contienen espacios internos (ej: "docker compose build backend").
# Sin comillas dobles aquí, bash hace word-splitting antes de pasarlas al SSH y el script remoto
# recibe $3=docker, $4=compose en lugar de $3="docker compose build backend" — root cause del bug OPS-FINAL 2026-05-11.
# eval en el script remoto (líneas +20) luego re-expande correctamente la string completa.
ssh "${SSH_TARGET}" bash -s -- "${VPS_APP_DIR}" "${VPS_TMP}" \
  "${COMPOSE_BUILD_CMD_1}" \
  "${COMPOSE_BUILD_CMD_2}" \
  "${COMPOSE_UP_CMD}" << 'REMOTE_SCRIPT'
APP_DIR="$1"
TARBALL="$2"
BUILD_CMD_1="$3"
BUILD_CMD_2="$4"
UP_CMD="$5"

set -euo pipefail

echo "[VPS] Extracting tarball to ${APP_DIR} ..."
mkdir -p "${APP_DIR}"
tar xzf "${TARBALL}" -C "${APP_DIR}"

echo "[VPS] Cleaning up remote tarball..."
rm -f "${TARBALL}"

echo "[VPS] Changing to app dir..."
cd "${APP_DIR}"

echo "[VPS] Running: ${BUILD_CMD_1}"
eval "${BUILD_CMD_1}"

# Second build only for 'all' target — sequential to avoid VPS 2GB OOM
if [ -n "${BUILD_CMD_2}" ]; then
  echo "[VPS] Running: ${BUILD_CMD_2}"
  eval "${BUILD_CMD_2}"
fi

echo "[VPS] Running: ${UP_CMD}"
eval "${UP_CMD}"

echo "[VPS] Deploy commands done."
REMOTE_SCRIPT

success "Remote deploy finished."

# ── Step 5: Show container status ─────────────────────────────────────────────
header "Step 5/5: Container status"
ssh "${SSH_TARGET}" "cd ${VPS_APP_DIR} && docker compose ps"

# ── Summary ───────────────────────────────────────────────────────────────────
ELAPSED="$(elapsed_seconds)"
echo ""
echo -e "${BOLD}${GREEN}Deploy completed in ${ELAPSED}s${RESET}"
echo -e "  Target  : ${TARGET}"
echo -e "  VPS     : ${SSH_TARGET}:${VPS_APP_DIR}"
echo ""
info "Tail logs: ssh ${SSH_TARGET} 'cd ${VPS_APP_DIR} && docker compose logs -f --tail=50'"
info "Rollback : ssh ${SSH_TARGET} 'bash /home/deploy/scripts/restore-db.sh <backup_file>'"

# ── Optional post-deploy smoke test ──────────────────────────────────────────
# Run the smoke suite automatically after a successful deploy unless the caller
# explicitly opts out with SKIP_SMOKE=1. A smoke failure is WARNING-level:
# it prints loudly but does NOT cause this deploy script to exit non-zero —
# the deploy itself succeeded. The operator decides whether to roll back.
#
# Spring Boot needs ~2-3min to warm up after container recreation (--wait in
# docker compose up ensures the healthcheck is UP, but the smoke suite also
# adds a safety margin). If the container was already healthy (rolling restart),
# the boot delay is much shorter.
#
# To force the smoke check even when deploying only backend or frontend, set:
#   SMOKE_POST_DEPLOY=1 bash scripts/local-deploy.sh backend
if [ "${SKIP_SMOKE:-0}" != "1" ]; then
  echo ""
  header "Post-deploy smoke test"
  SMOKE_SCRIPT="${SCRIPT_DIR}/smoke-test.sh"
  if [ ! -f "${SMOKE_SCRIPT}" ]; then
    warn "smoke-test.sh not found at ${SMOKE_SCRIPT} — skipping smoke check."
  else
    info "Running smoke suite against https://vinda.app (timeout per check: 8s)..."
    if bash "${SMOKE_SCRIPT}"; then
      success "Smoke test PASSED — production looks healthy."
    else
      warn "═══════════════════════════════════════════════════"
      warn "SMOKE TEST FAILED — deploy was applied, but one or"
      warn "more production checks failed. Review the output"
      warn "above and consider whether a rollback is needed."
      warn "═══════════════════════════════════════════════════"
      # Intentional: do NOT exit 1 here. The deploy completed successfully;
      # the smoke failure is a post-deploy signal, not a deploy error.
      # The operator decides whether to roll back (see RUNBOOK.md rollback section).
    fi
  fi
fi
