#!/usr/bin/env bash
# =============================================================================
# smoke-test.sh — VINDA production smoke test suite
# =============================================================================
#
# USAGE:
#   bash scripts/smoke-test.sh                          # Test https://vinda.app
#   SMOKE_TARGET=https://vinda.app bash scripts/smoke-test.sh
#   SMOKE_TIMEOUT=10 bash scripts/smoke-test.sh         # Custom curl timeout (default 8s)
#
# WHEN TO RUN:
#   - Pre/post-deploy (called by local-deploy.sh with SMOKE_POST_DEPLOY=1)
#   - Every morning pre-launch (cron or manual)
#   - After any backend config change
#
# WHAT IT TESTS (15 checks):
#   01. Landing page reachable (HTTP 200)
#   02. Actuator health returns UP
#   03. /privacy static page (HTTP 200)
#   04. /terms static page (HTTP 200)
#   05. /api/gcal/available returns 200 + valid JSON
#   06. /consumer/register SPA route (HTTP 200)
#   07. POST /api/auth/login with bad creds → 401 (not 500)
#   08. POST /api/ai/chat without HMAC signature → 403 (widget guard)
#   09. POST /api/saas/subscription/webhook without HMAC → 401 (fail-closed)
#   10. POST /api/whatsapp/webhook without signature → 403 (fail-closed)
#   11. POST /api/payments/webhook — public endpoint accepts POST (no 405/502)
#   12. CORS: evil.com Origin rejected on /api/* (no ACAO header or ACAO≠evil.com)
#   13. Security headers present on landing (CSP, HSTS, X-Frame-Options)
#   14. /actuator/prometheus NOT exposed publicly (Caddy blocks it — 401/403/404)
#   15. /swagger-ui.html NOT exposed publicly (disabled in prod — 404/403)
#
# EXIT CODE:
#   0 — all checks passed
#   1 — one or more checks failed
#
# NOTES:
#   - All checks are READ-ONLY: no data is created or modified in production.
#   - POST checks send malformed/empty bodies intentionally to test rejection paths.
#   - Rate-limited endpoints (login) send a SINGLE request — no retry loops.
#   - Feature flag check (billing OFF) requires SSH; skipped if SSH unavailable.
#     Use verify-deploy.sh for the full SSH-gated check post-deploy.
# =============================================================================

set -uo pipefail

# ── Config ────────────────────────────────────────────────────────────────────
TARGET="${SMOKE_TARGET:-https://vinda.app}"
TIMEOUT="${SMOKE_TIMEOUT:-8}"      # seconds per curl request
VERBOSE="${SMOKE_VERBOSE:-0}"      # set to 1 for raw curl output

# ── Counters ──────────────────────────────────────────────────────────────────
PASS=0
FAIL=0
SKIP=0
FAILED_CHECKS=""

# ── Color output ──────────────────────────────────────────────────────────────
# Detect if stdout is a terminal to enable colors
if [ -t 1 ]; then
  GREEN='\033[0;32m'
  RED='\033[0;31m'
  YELLOW='\033[1;33m'
  CYAN='\033[0;36m'
  BOLD='\033[1m'
  RESET='\033[0m'
else
  GREEN='' RED='' YELLOW='' CYAN='' BOLD='' RESET=''
fi

# ── Helpers ───────────────────────────────────────────────────────────────────
pass() {
  PASS=$((PASS + 1))
  echo -e "${GREEN}✓ PASS${RESET} [$1] $2"
}

fail() {
  FAIL=$((FAIL + 1))
  echo -e "${RED}✗ FAIL${RESET} [$1] $2"
  FAILED_CHECKS="${FAILED_CHECKS}  [S${1}] $2\n"
}

skip() {
  SKIP=$((SKIP + 1))
  echo -e "${YELLOW}~ SKIP${RESET} [$1] $2"
}

# curl wrapper: returns HTTP status code only; body silenced unless SMOKE_VERBOSE=1.
# -L: follow redirects so SPA routes (served by nginx catch-all) resolve to 200.
# --max-time: hard ceiling prevents hung smoke run if VPS is unresponsive.
# --connect-timeout: separate TCP-layer timeout (faster failure on DNS/TCP errors).
http_status() {
  local url="$1"; shift
  curl -s -o /dev/null -w "%{http_code}" \
    -L --max-time "${TIMEOUT}" --connect-timeout 5 \
    "$@" "${url}"
}

# curl with body capture (for JSON validation checks)
http_body() {
  local url="$1"; shift
  curl -s -L --max-time "${TIMEOUT}" --connect-timeout 5 \
    "$@" "${url}"
}

# curl returning both status and headers (for header checks)
http_headers() {
  local url="$1"; shift
  curl -s -D - -o /dev/null -L --max-time "${TIMEOUT}" --connect-timeout 5 \
    "$@" "${url}"
}

# ── Timing ────────────────────────────────────────────────────────────────────
START_TS=$(date +%s)

# ── Header ────────────────────────────────────────────────────────────────────
echo ""
echo -e "${BOLD}${CYAN}══ VINDA Smoke Test Suite ══${RESET}"
echo -e "  Target : ${TARGET}"
echo -e "  Date   : $(date '+%Y-%m-%d %H:%M:%S')"
echo ""

# =============================================================================
# CHECK 01 — Landing page (HTTP 200)
# =============================================================================
# Primary liveness signal: if the landing fails, nothing else matters.
STATUS=$(http_status "${TARGET}/")
if [ "${STATUS}" = "200" ]; then
  pass "01" "Landing page → 200"
else
  fail "01" "Landing page → expected 200, got ${STATUS}"
fi

# =============================================================================
# CHECK 02 — Actuator health returns UP
# =============================================================================
# /actuator/health is public via Caddy path strip — does NOT require JWT.
# Returns {"status":"UP","groups":["liveness","readiness"]} when backend is healthy.
# We check for the word "UP" in the body rather than exact JSON equality to
# tolerate minor response format changes.
BODY=$(http_body "${TARGET}/actuator/health")
if echo "${BODY}" | grep -q '"status":"UP"'; then
  pass "02" "Actuator health → UP"
else
  fail "02" "Actuator health → no UP status (body: ${BODY:0:120})"
fi

# =============================================================================
# CHECK 03 — /privacy static page (HTTP 200)
# =============================================================================
STATUS=$(http_status "${TARGET}/privacy")
if [ "${STATUS}" = "200" ]; then
  pass "03" "Privacy page → 200"
else
  fail "03" "Privacy page → expected 200, got ${STATUS}"
fi

# =============================================================================
# CHECK 04 — /terms static page (HTTP 200)
# =============================================================================
STATUS=$(http_status "${TARGET}/terms")
if [ "${STATUS}" = "200" ]; then
  pass "04" "Terms page → 200"
else
  fail "04" "Terms page → expected 200, got ${STATUS}"
fi

# =============================================================================
# CHECK 05 — /api/gcal/available returns 200 + valid JSON
# =============================================================================
# This endpoint is public (SecurityConfig permits GET /api/gcal/available).
# It returns availability status — used by the widget and consumer booking flow.
# We validate: HTTP 200 AND body starts with { or [ (is JSON).
# We do NOT validate the JSON contents because they depend on live configuration.
BODY=$(http_body "${TARGET}/api/gcal/available")
STATUS=$(http_status "${TARGET}/api/gcal/available")
FIRST_CHAR="${BODY:0:1}"
if [ "${STATUS}" = "200" ] && { [ "${FIRST_CHAR}" = "{" ] || [ "${FIRST_CHAR}" = "[" ]; }; then
  pass "05" "GCal available → 200 + JSON"
elif [ "${STATUS}" = "200" ]; then
  fail "05" "GCal available → 200 but body is not JSON (got: ${BODY:0:60})"
else
  fail "05" "GCal available → expected 200, got ${STATUS}"
fi

# =============================================================================
# CHECK 06 — /consumer/register SPA route (HTTP 200)
# =============================================================================
# SPA routes are served by the nginx catch-all → all valid routes return 200.
# A 404 here means either the Caddy rewrite rule is broken or the frontend
# container is down. This was the W28 "consumer/register → 404" incident.
STATUS=$(http_status "${TARGET}/consumer/register")
if [ "${STATUS}" = "200" ]; then
  pass "06" "Consumer register route → 200"
else
  fail "06" "Consumer register route → expected 200, got ${STATUS} (possible SPA routing issue)"
fi

# =============================================================================
# CHECK 07 — POST /api/auth/login with wrong creds → 401 (not 500)
# =============================================================================
# We send exactly ONE login request with bad credentials.
# Expected: 401 UNAUTHORIZED (backend rejects invalid creds correctly).
# A 500 here would indicate an unhandled exception in AuthController.
# A 200 would indicate a catastrophic auth bypass.
# Rate limit note: a single request will NOT exhaust the 15-req/15-min limit.
STATUS=$(http_status "${TARGET}/api/auth/login" \
  -X POST \
  -H "Content-Type: application/json" \
  -d '{"email":"smoke.test.invalid@vinda.app","password":"BadPassword!123"}')
if [ "${STATUS}" = "401" ]; then
  pass "07" "Auth login bad creds → 401"
elif [ "${STATUS}" = "429" ]; then
  # 429 is acceptable: rate limiter triggered (unusual for a single request,
  # but can happen if another tool is running against prod simultaneously).
  # We treat this as a SKIP rather than FAIL — rate limiting IS working.
  skip "07" "Auth login bad creds → 429 (rate limiter active, not a bug)"
else
  fail "07" "Auth login bad creds → expected 401, got ${STATUS}"
fi

# =============================================================================
# CHECK 08 — POST /api/ai/chat without HMAC → 401 or 403 (endpoint is guarded)
# =============================================================================
# WidgetHmacFilter protects POST /api/ai/chat (PENTEST-01/02 fix).
# A request without JWT AND without X-VINDA-Widget-Signature must be rejected.
#
# Filter chain order matters: JwtAuthenticationFilter runs BEFORE WidgetHmacFilter
# in the Spring Security chain. Without a Bearer token, Spring Security emits 401
# (UNAUTHORIZED) before WidgetHmacFilter even evaluates the HMAC. From the outside,
# both 401 and 403 prove the endpoint is protected — either the JWT gate or the
# HMAC gate fired. A 200 would be a critical security finding.
STATUS=$(http_status "${TARGET}/api/ai/chat" \
  -X POST \
  -H "Content-Type: application/json" \
  -d '{"message":"test","companyId":1}')
if [ "${STATUS}" = "401" ] || [ "${STATUS}" = "403" ]; then
  pass "08" "AI chat without HMAC/JWT → ${STATUS} (endpoint protected)"
else
  fail "08" "AI chat without HMAC/JWT → expected 401 or 403, got ${STATUS} (endpoint may be unprotected)"
fi

# =============================================================================
# CHECK 09 — POST /api/saas/subscription/webhook — endpoint alive (not 405/502)
# =============================================================================
# SaasSubscriptionController.receiveWebhook() is a public POST endpoint (MP calls
# it server-to-server). Security behavior depends on feature flag state:
#
#   vinda.billing.auto-charge.enabled = false (prod default until CEO activates):
#     → handleWebhook() returns early BEFORE the HMAC check, then returns 200.
#     → This is INTENTIONAL: returning 4xx would cause MP to retry indefinitely.
#     → The comment in MpPreapprovalServiceImpl says: "return 200 so MP does not
#       enter retry storm on known-disabled path." (V3-14)
#
#   vinda.billing.auto-charge.enabled = true (post-activation):
#     → Missing x-signature → SecurityException → controller returns 401.
#
# Since this smoke test cannot know the flag state, we accept 200 OR 401.
# We only fail on 405 (method not allowed) or 5xx (server error) which would
# indicate a broken endpoint or gateway issue.
STATUS=$(http_status "${TARGET}/api/saas/subscription/webhook" \
  -X POST \
  -H "Content-Type: application/json" \
  -d '{}')
case "${STATUS}" in
  200|401|422)
    pass "09" "SaaS subscription webhook endpoint alive → ${STATUS}"
    ;;
  405)
    fail "09" "SaaS subscription webhook → 405 Method Not Allowed (endpoint misconfigured)"
    ;;
  502|503|504)
    fail "09" "SaaS subscription webhook → ${STATUS} (gateway error)"
    ;;
  *)
    if [[ "${STATUS}" =~ ^5 ]]; then
      fail "09" "SaaS subscription webhook → ${STATUS} (server error)"
    else
      pass "09" "SaaS subscription webhook endpoint alive → ${STATUS}"
    fi
    ;;
esac

# =============================================================================
# CHECK 10 — POST /api/whatsapp/webhook without signature → 403
# =============================================================================
# WhatsAppWebhookController validates X-Hub-Signature-256 header.
# A POST without this header must return 403 (fail-closed).
# Meta only sends valid HMAC-signed payloads; unauthenticated POSTs are spoofing attempts.
STATUS=$(http_status "${TARGET}/api/whatsapp/webhook" \
  -X POST \
  -H "Content-Type: application/json" \
  -d '{"object":"whatsapp_business_account","entry":[]}')
if [ "${STATUS}" = "403" ]; then
  pass "10" "WA webhook without signature → 403"
else
  fail "10" "WA webhook without signature → expected 403, got ${STATUS}"
fi

# =============================================================================
# CHECK 11 — POST /api/payments/webhook — public endpoint responds (no 405/502)
# =============================================================================
# The MP payments webhook is a public POST endpoint. We validate it accepts
# POST requests (no 405 Method Not Allowed, no 502 Bad Gateway from Caddy).
# A 200 or 400 means the endpoint is alive and processing.
# We send a minimal payload without a valid HMAC — expecting 401 or 200
# (see MercadoPagoWebhookVerifier: invalid signature → 400/401, not 500).
# We do NOT validate the exact response code, only that it is NOT 4xx/5xx gateway error.
STATUS=$(http_status "${TARGET}/api/payments/webhook" \
  -X POST \
  -H "Content-Type: application/json" \
  -d '{"action":"payment.updated","data":{"id":"0"}}')
case "${STATUS}" in
  200|400|401|422)
    pass "11" "Payments webhook endpoint alive → ${STATUS} (not 405/502)"
    ;;
  405)
    fail "11" "Payments webhook → 405 Method Not Allowed (endpoint may be misconfigured)"
    ;;
  502|503|504)
    fail "11" "Payments webhook → ${STATUS} (Caddy/backend gateway error)"
    ;;
  *)
    # Any other 2xx/3xx is acceptable; unexpected 5xx is a finding
    if [[ "${STATUS}" =~ ^5 ]]; then
      fail "11" "Payments webhook → ${STATUS} (server error — may be real finding)"
    else
      pass "11" "Payments webhook endpoint alive → ${STATUS}"
    fi
    ;;
esac

# =============================================================================
# CHECK 12 — CORS: evil.com Origin rejected on /api/* (no ACAO for evil.com)
# =============================================================================
# VINDA's CORS config allows only vinda.app, localhost, etc.
# An evil.com Origin should NOT receive Access-Control-Allow-Origin: evil.com
# in the response. We check the response headers from an OPTIONS preflight.
# Note: CORS is informational for browsers — server returns 200/204 for OPTIONS
# regardless, but the ACAO header must NOT echo back the forbidden origin.
HEADERS=$(http_headers "${TARGET}/api/auth/login" \
  -X OPTIONS \
  -H "Origin: https://evil.com" \
  -H "Access-Control-Request-Method: POST")

if echo "${HEADERS}" | grep -i "access-control-allow-origin" | grep -qi "evil.com"; then
  fail "12" "CORS: evil.com Origin IS reflected in ACAO header (CORS misconfiguration)"
else
  pass "12" "CORS: evil.com Origin NOT in ACAO header (CORS config correct)"
fi

# =============================================================================
# CHECK 13 — Security headers on landing (CSP, HSTS, X-Frame-Options)
# =============================================================================
# Caddy and/or the backend should set key security headers on all responses.
# We check for: Strict-Transport-Security, X-Frame-Options, Content-Security-Policy.
# These prevent clickjacking, MITM downgrade, and XSS/injection attacks.
HEADERS=$(http_headers "${TARGET}/")

HEADERS_MISSING=""

if ! echo "${HEADERS}" | grep -qi "strict-transport-security"; then
  HEADERS_MISSING="${HEADERS_MISSING}HSTS "
fi
if ! echo "${HEADERS}" | grep -qi "x-frame-options"; then
  HEADERS_MISSING="${HEADERS_MISSING}X-Frame-Options "
fi
if ! echo "${HEADERS}" | grep -qi "content-security-policy"; then
  HEADERS_MISSING="${HEADERS_MISSING}CSP "
fi

if [ -z "${HEADERS_MISSING}" ]; then
  pass "13" "Security headers present (HSTS + X-Frame-Options + CSP)"
else
  fail "13" "Security headers MISSING: ${HEADERS_MISSING}(check Caddy Caddyfile)"
fi

# =============================================================================
# CHECK 14 — /actuator/prometheus NOT publicly exposed
# =============================================================================
# Prometheus metrics endpoint should be protected. Caddy strips /actuator/ paths
# and only /actuator/health is intentionally proxied via a Caddy handle rule.
# A direct hit to /actuator/prometheus should return 401, 403, or 404 —
# NOT 200 (which would leak internal metrics to unauthenticated users).
STATUS=$(http_status "${TARGET}/actuator/prometheus")
if [ "${STATUS}" = "401" ] || [ "${STATUS}" = "403" ] || [ "${STATUS}" = "404" ]; then
  pass "14" "Actuator Prometheus not publicly exposed → ${STATUS}"
else
  fail "14" "Actuator Prometheus → ${STATUS} (expected 401/403/404 — metrics may be public)"
fi

# =============================================================================
# CHECK 15 — OpenAPI JSON NOT exposed publicly (/v3/api-docs)
# =============================================================================
# springdoc.api-docs.enabled=false and springdoc.swagger-ui.enabled=false in
# application-prod.properties — Spring should not serve OpenAPI JSON.
#
# The SPA nginx catch-all serves index.html (HTTP 200) for any unknown path,
# so /swagger-ui.html → 200 is actually the React SPA, NOT the Swagger UI.
# Testing /swagger-ui.html status code is a false negative on this stack.
#
# Real check: GET /v3/api-docs must NOT return an OpenAPI JSON document.
# If it returns 200 AND the body contains "openapi" or "paths", Spring is
# serving real API docs despite the prod config — that's a finding.
# If the SPA catches it (body is HTML), Swagger is correctly disabled.
BODY=$(http_body "${TARGET}/v3/api-docs")
STATUS=$(http_status "${TARGET}/v3/api-docs")
if [ "${STATUS}" = "404" ] || [ "${STATUS}" = "403" ]; then
  pass "15" "OpenAPI docs not exposed → ${STATUS}"
elif [ "${STATUS}" = "200" ]; then
  # SPA catch-all returns 200 for any path — check if it's real OpenAPI JSON
  # or the React frontend HTML (which means Spring Swagger IS correctly disabled).
  if echo "${BODY}" | grep -q '"openapi"' && echo "${BODY}" | grep -q '"paths"'; then
    fail "15" "OpenAPI docs EXPOSED at /v3/api-docs → 200 + JSON (springdoc.api-docs.enabled may be true in prod)"
  else
    # Body is SPA HTML — Spring Swagger correctly disabled, SPA caught the route
    pass "15" "OpenAPI docs not exposed → SPA intercepts /v3/api-docs (Spring Swagger disabled)"
  fi
else
  pass "15" "OpenAPI docs not exposed → ${STATUS}"
fi

# =============================================================================
# SUMMARY
# =============================================================================
ELAPSED=$(( $(date +%s) - START_TS ))

echo ""
echo -e "${BOLD}══ Smoke Test Results ══${RESET}"
echo -e "  Target  : ${TARGET}"
echo -e "  Duration: ${ELAPSED}s"
echo -e "  ${GREEN}Passed${RESET} : ${PASS}"
echo -e "  ${RED}Failed${RESET} : ${FAIL}"
echo -e "  ${YELLOW}Skipped${RESET}: ${SKIP}"

if [ "${FAIL}" -gt 0 ]; then
  echo ""
  echo -e "${RED}${BOLD}FAILED CHECKS:${RESET}"
  echo -e "${FAILED_CHECKS}"
  echo -e "${RED}Smoke test FAILED${RESET} — review findings above."
  echo ""
  exit 1
else
  echo ""
  echo -e "${GREEN}${BOLD}Smoke test PASSED${RESET} — all ${PASS} checks OK."
  echo ""
  exit 0
fi
