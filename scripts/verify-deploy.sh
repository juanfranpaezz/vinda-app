#!/bin/bash
# verify-deploy.sh — Post-deploy verification for VINDA
# Runs: container health check, landing page check, actuator health, smoke tests
#
# Usage: bash scripts/verify-deploy.sh
# Returns: 0 on full pass, 1 on any failure

set -e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(dirname "$SCRIPT_DIR")"
VPS_HOST="deploy@216.238.120.91"
PROD_URL="https://vinda.app"

PASS_COUNT=0
FAIL_COUNT=0
FAILED_STEPS=""

log() {
  echo "[$(date '+%H:%M:%S')] $*"
}

pass() {
  log "✓ PASS: $1"
  PASS_COUNT=$((PASS_COUNT + 1))
}

fail() {
  log "✗ FAIL: $1"
  FAIL_COUNT=$((FAIL_COUNT + 1))
  FAILED_STEPS="${FAILED_STEPS}  - $1\n"
}

# ── Step 1: Check Docker containers on VPS ───────────────────────────────────
log "Step 1/4: Checking Docker containers on VPS..."

CONTAINER_OUTPUT=$(ssh -o ConnectTimeout=10 "$VPS_HOST" "docker ps --format '{{.Names}} {{.Status}}'" 2>&1) || {
  fail "SSH connection to VPS failed"
  CONTAINER_OUTPUT=""
}

if [ -n "$CONTAINER_OUTPUT" ]; then
  HEALTHY_COUNT=$(echo "$CONTAINER_OUTPUT" | grep -c "healthy\|Up" || true)
  if [ "$HEALTHY_COUNT" -ge 4 ]; then
    pass "Docker containers ($HEALTHY_COUNT healthy/up)"
  else
    fail "Docker containers (only $HEALTHY_COUNT healthy, expected 4)"
  fi
fi

# ── Step 2: Landing page loads ───────────────────────────────────────────────
log "Step 2/4: Checking landing page..."

if curl -sf "$PROD_URL/" -o /dev/null; then
  pass "Landing page loads (HTTP 200)"
else
  fail "Landing page unreachable"
fi

# ── Step 3: Actuator health ──────────────────────────────────────────────────
# SSH into VPS and exec inside the backend container — avoids Windows DNS
# false-positives when curling the actuator from a local machine. Port 8080
# is only exposed on the Docker-internal network, not on the host NIC, so
# a direct curl from outside never resolves (R-verified 2026-04-18).
log "Step 3/4: Checking actuator health (via VPS SSH + docker exec)..."

HEALTH_RESPONSE=$(ssh -o ConnectTimeout=10 "$VPS_HOST" \
  "docker exec vinda-backend wget -q -O- http://127.0.0.1:8080/actuator/health 2>/dev/null" \
  2>&1) || HEALTH_RESPONSE=""

if echo "$HEALTH_RESPONSE" | grep -q '"status":"UP"'; then
  pass "Actuator health endpoint returns UP (checked inside container)"
else
  # Graceful fallback: if SSH was already broken in Step 1, this is expected.
  # We warn rather than hard-fail so the rest of the summary still renders.
  log "WARN: Actuator check inconclusive (SSH unavailable or container not running)"
  fail "Actuator health check failed (see WARN above)"
fi

# ── Step 4: Run Playwright smoke tests ───────────────────────────────────────
log "Step 4/4: Running Playwright smoke tests..."

cd "$PROJECT_ROOT/e2e"

if SMOKE_BASE_URL="$PROD_URL" npx playwright test --project=smoke --reporter=list 2>&1; then
  pass "Playwright smoke tests"
else
  fail "Playwright smoke tests failed"
fi

# ── Summary ──────────────────────────────────────────────────────────────────
echo ""
echo "=========================================="
echo "  VERIFICATION SUMMARY"
echo "=========================================="
echo "  Passed: $PASS_COUNT"
echo "  Failed: $FAIL_COUNT"

if [ "$FAIL_COUNT" -gt 0 ]; then
  echo ""
  echo "  Failed steps:"
  echo -e "$FAILED_STEPS"
  echo ""
  echo "  RESULT: FAIL"
  exit 1
else
  echo ""
  echo "  RESULT: PASS"
  exit 0
fi
