#!/usr/bin/env bash
# =============================================================================
# start-local.sh — Arranca VINDA completo en entorno local para testing CEO
# =============================================================================
#
# USAGE:
#   bash scripts/start-local.sh              # Arranca backend + frontend
#   bash scripts/start-local.sh backend      # Solo backend
#   bash scripts/start-local.sh frontend     # Solo frontend
#
# WHAT IT DOES:
#   1. Verifica que MySQL local esté corriendo en puerto 3306
#   2. Arranca backend (mvn spring-boot:run) con profile dev en background
#   3. Arranca frontend (npm run dev) en background
#   4. Loguea a logs/ separados por proceso
#   5. Imprime URLs y credenciales demo
#
# REQUIREMENTS:
#   - Java 17+ en PATH
#   - Maven 3.9+ en PATH
#   - Node 20+ y npm en PATH
#   - MySQL corriendo local: root/root1234, puerto 3306
#   - DB "vinda_db" creada (o usar reset-local-db.sh para crearla limpia)
#
# PORTS:
#   Backend  → http://localhost:8080
#   Frontend → http://localhost:3000
#
# =============================================================================

set -euo pipefail

# ── Config ────────────────────────────────────────────────────────────────────
# Script lives in scripts/; project root is one level up
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

BACKEND_DIR="${PROJECT_ROOT}/backend"
FRONTEND_DIR="${PROJECT_ROOT}/frontend"
LOGS_DIR="${PROJECT_ROOT}/logs"

# Local MySQL credentials per feedback_mysql_local.md — root/root1234
DB_HOST="localhost"
DB_PORT="3306"
DB_NAME="vinda_db"
DB_USER="root"
DB_PASS="root1234"

# Backend starts on 8080, frontend on 3000 per vite.config.js
BACKEND_PORT="8080"
FRONTEND_PORT="3000"

# Log files — one per process so logs don't interleave
BACKEND_LOG="${LOGS_DIR}/backend.log"
FRONTEND_LOG="${LOGS_DIR}/frontend.log"

# PID files — used by stop-local.sh and for detecting already-running processes
BACKEND_PID_FILE="${LOGS_DIR}/backend.pid"
FRONTEND_PID_FILE="${LOGS_DIR}/frontend.pid"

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
  all|backend|frontend) ;;
  *)
    error "Invalid argument: '${TARGET}'"
    echo "Usage: bash scripts/start-local.sh [all|backend|frontend]"
    exit 1
    ;;
esac

# ── Helpers ───────────────────────────────────────────────────────────────────

# Verify a TCP port is accessible (requires nc or bash /dev/tcp fallback)
port_open() {
  local host="$1" port="$2"
  # Try bash TCP pseudo-device first (available on Linux/Mac/Git Bash)
  if (echo > "/dev/tcp/${host}/${port}") 2>/dev/null; then
    return 0
  fi
  # Fallback: nc (netcat)
  if command -v nc >/dev/null 2>&1; then
    nc -z -w2 "${host}" "${port}" 2>/dev/null && return 0
  fi
  return 1
}

# Verify a TCP port is NOT in use (process would fail to bind otherwise)
port_free() {
  local port="$1"
  ! port_open "localhost" "${port}"
}

# ── Step 0: Setup ─────────────────────────────────────────────────────────────
header "VINDA Local — target: ${TARGET}"
mkdir -p "${LOGS_DIR}"
info "Logs dir  : ${LOGS_DIR}"
info "Project   : ${PROJECT_ROOT}"
echo ""

# ── Step 1: Verify tool dependencies ─────────────────────────────────────────
header "Step 1/4: Verificando dependencias"

check_tool() {
  local tool="$1" hint="$2"
  if ! command -v "${tool}" >/dev/null 2>&1; then
    error "${tool} no encontrado en PATH. ${hint}"
    exit 1
  fi
  success "${tool} OK ($(${tool} --version 2>&1 | head -1))"
}

if [[ "${TARGET}" == "all" || "${TARGET}" == "backend" ]]; then
  check_tool "java" "Instalar Java 17+: https://adoptium.net"
  check_tool "mvn"  "Instalar Maven 3.9+: https://maven.apache.org/download.cgi"
fi

if [[ "${TARGET}" == "all" || "${TARGET}" == "frontend" ]]; then
  check_tool "node" "Instalar Node 20+: https://nodejs.org"
  check_tool "npm"  "npm viene con Node"
fi

# ── Step 2: Verify MySQL is running ──────────────────────────────────────────
if [[ "${TARGET}" == "all" || "${TARGET}" == "backend" ]]; then
  header "Step 2/4: Verificando MySQL local"

  if ! port_open "${DB_HOST}" "${DB_PORT}"; then
    error "MySQL no está corriendo en ${DB_HOST}:${DB_PORT}."
    echo ""
    echo "  Para iniciarlo:"
    echo "    Windows (servicios): net start MySQL  (o desde Services panel)"
    echo "    Mac (Homebrew):      brew services start mysql"
    echo "    Linux:               sudo systemctl start mysql"
    echo ""
    echo "  Alternativa: usar reset-local-db.sh para crear la DB limpia primero."
    exit 1
  fi
  success "MySQL corriendo en ${DB_HOST}:${DB_PORT}"
else
  header "Step 2/4: Verificando MySQL — SKIP (target: ${TARGET})"
fi

# ── Step 3: Start backend ─────────────────────────────────────────────────────
if [[ "${TARGET}" == "all" || "${TARGET}" == "backend" ]]; then
  header "Step 3/4: Iniciando backend"

  if ! port_free "${BACKEND_PORT}"; then
    warn "Puerto ${BACKEND_PORT} ya está en uso — backend posiblemente ya corriendo."
    warn "Si querés reiniciarlo: matá el proceso y volvé a ejecutar este script."
  else
    # Activate Spring dev profile; vinda.demo.seed.enabled=true comes from application-dev.properties
    # Pass DB credentials via env vars so they match feedback_mysql_local.md defaults
    SPRING_DATASOURCE_USERNAME="${DB_USER}" \
    SPRING_DATASOURCE_PASSWORD="${DB_PASS}" \
    SPRING_DATASOURCE_URL="jdbc:mysql://${DB_HOST}:${DB_PORT}/${DB_NAME}?createDatabaseIfNotExist=true&useSSL=false&serverTimezone=America/Argentina/Buenos_Aires&allowPublicKeyRetrieval=true&characterEncoding=UTF-8&useUnicode=true" \
    nohup mvn -f "${BACKEND_DIR}/pom.xml" spring-boot:run \
      -Dspring-boot.run.profiles=dev \
      -Dspring-boot.run.jvmArguments="-Xms256m -Xmx512m" \
      > "${BACKEND_LOG}" 2>&1 &

    BACKEND_PID=$!
    echo "${BACKEND_PID}" > "${BACKEND_PID_FILE}"
    success "Backend iniciado (PID ${BACKEND_PID})"
    info "Log: ${BACKEND_LOG}"
    info "Esperando que Spring Boot arranque (~30-60s primera vez)..."
    echo ""

    # Poll until backend is up or timeout (90s — Spring Boot cold start with seed)
    # First boot + Hibernate schema creation + DemoDataSeeder can take ~60s
    MAX_WAIT=90
    WAITED=0
    while ! port_open "localhost" "${BACKEND_PORT}"; do
      sleep 3
      WAITED=$((WAITED + 3))
      if [[ "${WAITED}" -ge "${MAX_WAIT}" ]]; then
        warn "Backend no respondió en ${MAX_WAIT}s."
        warn "Puede estar tardando más. Revisá el log: tail -f ${BACKEND_LOG}"
        break
      fi
      echo -n "."
    done
    echo ""

    if port_open "localhost" "${BACKEND_PORT}"; then
      success "Backend UP en http://localhost:${BACKEND_PORT}"
      # Show companyId logged by DemoDataSeeder (helps CEO with AI chat URLs)
      DEMO_ID=$(grep -o "STUDIO PALERMO companyId = [0-9]*" "${BACKEND_LOG}" 2>/dev/null | tail -1 | grep -o "[0-9]*" || echo "ver log")
      if [[ "${DEMO_ID}" != "ver log" ]]; then
        info "Studio Palermo companyId = ${DEMO_ID}"
      fi
    fi
  fi
else
  header "Step 3/4: Backend — SKIP (target: ${TARGET})"
fi

# ── Step 4: Start frontend ────────────────────────────────────────────────────
if [[ "${TARGET}" == "all" || "${TARGET}" == "frontend" ]]; then
  header "Step 4/4: Iniciando frontend"

  if ! port_free "${FRONTEND_PORT}"; then
    warn "Puerto ${FRONTEND_PORT} ya está en uso — frontend posiblemente ya corriendo."
  else
    nohup npm --prefix "${FRONTEND_DIR}" run dev \
      > "${FRONTEND_LOG}" 2>&1 &

    FRONTEND_PID=$!
    echo "${FRONTEND_PID}" > "${FRONTEND_PID_FILE}"
    success "Frontend iniciado (PID ${FRONTEND_PID})"
    info "Log: ${FRONTEND_LOG}"

    # Frontend Vite dev server is fast (~5s) — wait briefly
    sleep 5
    if port_open "localhost" "${FRONTEND_PORT}"; then
      success "Frontend UP en http://localhost:${FRONTEND_PORT}"
    else
      warn "Frontend no respondió todavía. Revisá: tail -f ${FRONTEND_LOG}"
    fi
  fi
else
  header "Step 4/4: Frontend — SKIP (target: ${TARGET})"
fi

# ── Summary ───────────────────────────────────────────────────────────────────
echo ""
echo -e "${BOLD}${GREEN}════════════════════════════════════════════${RESET}"
echo -e "${BOLD}${GREEN}  VINDA LOCAL — ACCESOS${RESET}"
echo -e "${BOLD}${GREEN}════════════════════════════════════════════${RESET}"
echo ""
echo -e "  Frontend:   ${CYAN}http://localhost:3000${RESET}"
echo -e "  Backend:    ${CYAN}http://localhost:8080${RESET}"
echo -e "  Swagger UI: ${CYAN}http://localhost:8080/swagger-ui.html${RESET}"
echo ""
echo -e "${BOLD}  Credenciales demo (Studio Palermo):${RESET}"
echo "  Owner:       owner@studiopalermo.demo  / Coco1010"
echo "  Prof María:  maria.garcia@studiopalermo.demo / Prof2026!"
echo "  Cliente:     sofia.benitez@demo.com    / Demo1234!"
echo ""
echo -e "${BOLD}  Para NUEVO owner (Scenario A):${RESET}"
echo "  → http://localhost:3000/owner/register"
echo ""
echo -e "${BOLD}  Admin VINDA (Scenario C):${RESET}"
echo "  → Crear admin via DataSeeder (ver application-dev.properties)"
echo ""
echo -e "${BOLD}  Logs:${RESET}"
echo "  Backend:  tail -f ${BACKEND_LOG}"
echo "  Frontend: tail -f ${FRONTEND_LOG}"
echo ""
echo -e "${BOLD}  Para detener:${RESET}"
[[ -f "${BACKEND_PID_FILE}" ]] && echo "  kill \$(cat ${BACKEND_PID_FILE})  # backend"
[[ -f "${FRONTEND_PID_FILE}" ]] && echo "  kill \$(cat ${FRONTEND_PID_FILE})  # frontend"
echo ""
