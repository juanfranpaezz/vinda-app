#!/usr/bin/env bash
# =============================================================================
# reset-local-db.sh — Reset completo de DB LOCAL para testing CEO
# =============================================================================
#
# USAGE:
#   bash scripts/reset-local-db.sh              # Preview + doble confirmación
#   bash scripts/reset-local-db.sh --yes        # Saltar confirmación (CI/scripts)
#
# WHAT IT DOES:
#   1. Muestra preview de qué datos existen actualmente
#   2. Pide doble confirmación antes de destruir
#   3. DROP DATABASE + CREATE DATABASE (clean slate)
#   4. Reinicia el backend si está corriendo (Hibernate recrea schema)
#      ó avisa que arranques con start-local.sh (Hibernate crea el schema en boot)
#
# IMPORTANT:
#   - Solo para MySQL LOCAL. NO tocar prod (variables hardcodeadas a localhost).
#   - Idempotente: si la DB no existe la crea igualmente.
#   - DemoDataSeeder re-corre automáticamente cuando el backend arranca
#     (vinda.demo.seed.enabled=true en application-dev.properties).
#
# LOCAL MYSQL CREDENTIALS (per feedback_mysql_local.md):
#   host: localhost  port: 3306  user: root  password: root1234
#
# =============================================================================

set -euo pipefail

# ── Config ────────────────────────────────────────────────────────────────────
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
LOGS_DIR="${PROJECT_ROOT}/logs"

# LOCAL credentials ONLY — never VPS/prod (those use Docker + .env file)
DB_HOST="localhost"
DB_PORT="3306"
DB_NAME="vinda_db"
DB_USER="root"
DB_PASS="root1234"

# PID file written by start-local.sh — used to restart backend after reset
BACKEND_PID_FILE="${LOGS_DIR}/backend.pid"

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
SKIP_CONFIRM=false
for arg in "$@"; do
  case "${arg}" in
    --yes|-y) SKIP_CONFIRM=true ;;
    *)
      error "Argumento desconocido: '${arg}'"
      echo "Usage: bash scripts/reset-local-db.sh [--yes]"
      exit 1
      ;;
  esac
done

# ── Helper: run a MySQL command locally ──────────────────────────────────────
# Wraps the mysql CLI so all queries go to local DB (not VPS).
# MYSQL_PWD avoids password prompt without exposing it on command line.
mysql_local() {
  MYSQL_PWD="${DB_PASS}" mysql -h"${DB_HOST}" -P"${DB_PORT}" -u"${DB_USER}" "$@"
}

# ── Step 0: Header ────────────────────────────────────────────────────────────
header "VINDA — RESET LOCAL DB"
echo ""
echo -e "  Host:     ${CYAN}${DB_HOST}:${DB_PORT}${RESET}"
echo -e "  Database: ${CYAN}${DB_NAME}${RESET}"
echo -e "  User:     ${CYAN}${DB_USER}${RESET}"
echo ""

# ── Step 1: Verify mysql client is available ──────────────────────────────────
header "Step 1/5: Verificando mysql client"

if ! command -v mysql >/dev/null 2>&1; then
  error "mysql CLI no encontrado en PATH."
  echo ""
  echo "  Opciones:"
  echo "    Windows: instalar MySQL Community https://dev.mysql.com/downloads/mysql/"
  echo "    Mac:     brew install mysql-client"
  echo "    Linux:   sudo apt install mysql-client"
  exit 1
fi
success "mysql CLI encontrado: $(mysql --version | head -1)"

# ── Step 2: Verify MySQL is reachable ────────────────────────────────────────
header "Step 2/5: Verificando conexión a MySQL local"

if ! mysql_local -e "SELECT 1;" >/dev/null 2>&1; then
  error "No se pudo conectar a MySQL en ${DB_HOST}:${DB_PORT} con usuario ${DB_USER}."
  echo ""
  echo "  Verificá:"
  echo "    1. MySQL está corriendo (net start MySQL en Windows / brew services start mysql en Mac)"
  echo "    2. El password es '${DB_PASS}' (se puede cambiar editando este script)"
  exit 1
fi
success "Conexión MySQL OK"

# ── Step 3: Preview del estado actual ────────────────────────────────────────
header "Step 3/5: Preview — datos actuales en ${DB_NAME}"

DB_EXISTS=$(mysql_local -sN -e \
  "SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name='${DB_NAME}';" 2>/dev/null || echo "0")

if [[ "${DB_EXISTS}" == "0" ]]; then
  info "La base de datos '${DB_NAME}' NO existe todavía — se creará limpia."
  TABLE_COUNT=0
  ROW_COUNTS=""
else
  TABLE_COUNT=$(mysql_local -sN -e \
    "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='${DB_NAME}';" 2>/dev/null || echo "0")

  info "Base de datos '${DB_NAME}' existe con ${TABLE_COUNT} tablas."

  # Show row counts for key tables so CEO knows what data will be lost
  if [[ "${TABLE_COUNT}" -gt 0 ]]; then
    echo ""
    echo "  Datos que se PERDERÁN (no recuperables sin backup):"
    for TABLE in user_account company appointment service professional_profile client_profile; do
      COUNT=$(mysql_local -sN "${DB_NAME}" -e \
        "SELECT COUNT(*) FROM \`${TABLE}\`;" 2>/dev/null || echo "N/A")
      printf "    %-35s %s filas\n" "${TABLE}" "${COUNT}"
    done
    echo ""
  fi
fi

# ── Step 4: Doble confirmación ────────────────────────────────────────────────
header "Step 4/5: Confirmación"

if [[ "${SKIP_CONFIRM}" == "true" ]]; then
  warn "--yes flag detectado. Saltando confirmación."
else
  echo -e "${RED}${BOLD}  ADVERTENCIA: Esto BORRARÁ TODOS LOS DATOS de '${DB_NAME}'.${RESET}"
  echo "  No hay backup automático (es tu DB local, no producción)."
  echo ""
  echo "  Después del reset, al arrancar el backend con start-local.sh:"
  echo "    • Hibernate recrea el schema automáticamente (ddl-auto=update)"
  echo "    • DemoDataSeeder crea Studio Palermo + datos de prueba"
  echo "    • El companyId de Studio Palermo se logueará en logs/backend.log"
  echo ""

  # First confirmation
  read -r -p "  Primera confirmación — escribí 'RESET' para continuar: " resp1
  if [[ "${resp1}" != "RESET" ]]; then
    info "Cancelado. No se modificó nada."
    exit 0
  fi

  # Second confirmation — reduces chance of accidental run
  read -r -p "  Segunda confirmación — escribí el nombre de la DB ('${DB_NAME}'): " resp2
  if [[ "${resp2}" != "${DB_NAME}" ]]; then
    info "Cancelado. No se modificó nada."
    exit 0
  fi
fi

echo ""
info "Confirmación OK. Procediendo con el reset..."

# ── Step 5: Drop + Create database ───────────────────────────────────────────
header "Step 5/5: Drop + Create database"

# Disable FK checks before drop to avoid constraint errors on partial schemas
mysql_local -e "
  SET FOREIGN_KEY_CHECKS = 0;
  DROP DATABASE IF EXISTS \`${DB_NAME}\`;
  CREATE DATABASE \`${DB_NAME}\`
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;
  SET FOREIGN_KEY_CHECKS = 1;
"

success "Base de datos '${DB_NAME}' recreada limpia."

# ── Restart backend if it was running ────────────────────────────────────────
echo ""
if [[ -f "${BACKEND_PID_FILE}" ]]; then
  STORED_PID=$(cat "${BACKEND_PID_FILE}")
  if kill -0 "${STORED_PID}" 2>/dev/null; then
    warn "Backend corriendo (PID ${STORED_PID}) — tiene que reiniciarse para que Hibernate recree el schema."
    warn "Matá el proceso y volvé a ejecutar: bash scripts/start-local.sh"
    echo ""
    echo "  Opción rápida:"
    echo "    kill ${STORED_PID} && bash scripts/start-local.sh"
  else
    # PID file is stale
    rm -f "${BACKEND_PID_FILE}"
    info "Backend no estaba corriendo."
  fi
else
  info "Backend no estaba corriendo."
fi

# ── Summary ───────────────────────────────────────────────────────────────────
echo ""
echo -e "${BOLD}${GREEN}════════════════════════════════════════════${RESET}"
echo -e "${BOLD}${GREEN}  RESET COMPLETADO${RESET}"
echo -e "${BOLD}${GREEN}════════════════════════════════════════════${RESET}"
echo ""
echo "  Base '${DB_NAME}' está limpia y lista."
echo ""
echo "  Próximos pasos:"
echo "    1. bash scripts/start-local.sh"
echo "       → Arranca backend + frontend"
echo "       → Hibernate crea el schema (ddl-auto=update)"
echo "       → DemoDataSeeder crea Studio Palermo automáticamente"
echo ""
echo "    2. Abrí http://localhost:3000"
echo ""
echo "    3. Para verificar el seed:"
echo "       grep 'STUDIO PALERMO companyId' logs/backend.log"
echo ""
