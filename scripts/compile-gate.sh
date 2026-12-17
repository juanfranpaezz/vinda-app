#!/bin/bash
# compile-gate.sh — Full compilation check across all VINDA modules
# Runs: backend compile, frontend build, mobile typecheck
#
# Usage: bash scripts/compile-gate.sh
# Returns: 0 if ALL pass, 1 if any fail

PROJECT_ROOT="C:/Users/pezfr/OneDrive/Escritorio/VINDA"

BACKEND_STATUS="SKIP"
FRONTEND_STATUS="SKIP"
MOBILE_STATUS="SKIP"

echo "=========================================="
echo "  VINDA COMPILE GATE"
echo "  $(date '+%Y-%m-%d %H:%M:%S')"
echo "=========================================="
echo ""

# ── Backend ──────────────────────────────────────────────────────────────────
echo "[1/3] Backend: mvn compile..."
cd "$PROJECT_ROOT/backend"
if mvn -q compile -DskipTests 2>&1; then
  BACKEND_STATUS="PASS"
  echo "      Backend: PASS"
else
  BACKEND_STATUS="FAIL"
  echo "      Backend: FAIL"
fi

echo ""

# ── Frontend ─────────────────────────────────────────────────────────────────
echo "[2/3] Frontend: npm run build..."
cd "$PROJECT_ROOT/frontend"
if npm run build 2>&1; then
  FRONTEND_STATUS="PASS"
  echo "      Frontend: PASS"
else
  FRONTEND_STATUS="FAIL"
  echo "      Frontend: FAIL"
fi

echo ""

# ── Mobile ───────────────────────────────────────────────────────────────────
echo "[3/3] Mobile: npx tsc --noEmit..."
cd "$PROJECT_ROOT/mobile"
if npx tsc --noEmit 2>&1; then
  MOBILE_STATUS="PASS"
  echo "      Mobile: PASS"
else
  MOBILE_STATUS="FAIL"
  echo "      Mobile: FAIL"
fi

echo ""

# ── Summary ──────────────────────────────────────────────────────────────────
echo "=========================================="
echo "  COMPILE GATE SUMMARY"
echo "=========================================="
echo "  Backend:  [$BACKEND_STATUS]"
echo "  Frontend: [$FRONTEND_STATUS]"
echo "  Mobile:   [$MOBILE_STATUS]"
echo "=========================================="

if [ "$BACKEND_STATUS" = "PASS" ] && [ "$FRONTEND_STATUS" = "PASS" ] && [ "$MOBILE_STATUS" = "PASS" ]; then
  echo ""
  echo "  RESULT: ALL PASS"
  exit 0
else
  echo ""
  echo "  RESULT: SOME FAILED"
  exit 1
fi
