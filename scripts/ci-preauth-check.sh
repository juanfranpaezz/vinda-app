#!/usr/bin/env bash
# ci-preauth-check.sh — Static guard: detect @RestController endpoints lacking @PreAuthorize.
#
# WHY: Spring Security's SecurityConfig.permitAll() is runtime config; this guard adds a compile-time
# (CI) cross-check that prevents accidentally shipping new authenticated endpoints without @PreAuthorize.
# Mirrors the principle behind backend OWASP gate and R-04 multi-tenant invariant.
#
# MODE: WARNING by default (--fail flag enables hard failure).
# Rationale: first run may detect legacy files. CEO decides the severity escalation.
#
# WHITELIST: controllers whose *entire purpose* is public/anonymous access (verified against
# SecurityConfig.java permitAll() rules as of 2026-04-23). Update this list when adding new
# intentionally-public controllers.
#
# Usage:
#   ./scripts/ci-preauth-check.sh              # warning mode (exit 0 even with violations)
#   ./scripts/ci-preauth-check.sh --fail       # hard-fail mode (exit 1 on any violation)

set -euo pipefail

BACKEND_SRC="${BACKEND_SRC:-backend/src/main/java/com/vinda/vinda/controller}"
FAIL_MODE=false
if [[ "${1:-}" == "--fail" ]]; then
  FAIL_MODE=true
fi

# Whitelisted controller files — intentionally public (no @PreAuthorize needed).
# Verified against SecurityConfig.java permitAll() rules 2026-04-23.
WHITELIST=(
  # /api/public/** — public business wall, companies, reviews, help, social proof
  "PublicAvailabilityController.java"
  "PublicBranchAvailabilityController.java"
  "PublicBranchController.java"
  "PublicBusinessResolverController.java"
  "PublicCompanyController.java"
  "PublicHelpController.java"
  "PublicProfessionalController.java"
  "PublicReviewsController.java"
  "PublicRoomAvailabilityController.java"
  "PublicSocialProofController.java"
  "UnifiedSearchController.java"
  # /api/session/init — widget session cookie init (public per SecurityConfig line 166)
  "SessionInitController.java"
  # /api/health/** — synthetic health check (public for UptimeRobot)
  "SyntheticHealthController.java"
  # /api/whatsapp/** — Meta server-to-server webhook (HMAC verified inside controller)
  "WhatsAppWebhookController.java"
)

# Build grep pattern for whitelist exclusion
WHITELIST_PATTERN=$(printf "|%s" "${WHITELIST[@]}")
WHITELIST_PATTERN="${WHITELIST_PATTERN:1}"  # remove leading |

echo "=== VINDA Pre-Auth Static Guard (ci-preauth-check.sh) ==="
echo "Mode: $([ "$FAIL_MODE" = true ] && echo 'HARD-FAIL' || echo 'WARNING')"
echo "Scanning: $BACKEND_SRC"
echo ""

VIOLATIONS=()
CHECKED=0

while IFS= read -r -d '' file; do
  basename_file=$(basename "$file")

  # Skip test files
  if [[ "$file" == *"/test/"* ]]; then
    continue
  fi

  # Skip whitelisted controllers
  is_whitelisted=false
  for w in "${WHITELIST[@]}"; do
    if [[ "$basename_file" == "$w" ]]; then
      is_whitelisted=true
      break
    fi
  done
  if $is_whitelisted; then
    continue
  fi

  # Check if file has @RestController
  if ! grep -q "@RestController" "$file"; then
    continue
  fi

  CHECKED=$((CHECKED + 1))

  # Check if file has @PreAuthorize (class-level OR method-level)
  if ! grep -q "@PreAuthorize" "$file"; then
    VIOLATIONS+=("$file")
  fi
done < <(find "$BACKEND_SRC" -name "*.java" -print0 2>/dev/null)

echo "Checked $CHECKED @RestController files (${#WHITELIST[@]} whitelisted)"
echo ""

if [[ ${#VIOLATIONS[@]} -eq 0 ]]; then
  echo "[PASS] All non-whitelisted @RestControllers have @PreAuthorize."
  exit 0
fi

LEVEL=$([ "$FAIL_MODE" = true ] && echo 'FAIL' || echo 'WARN')
echo "[$LEVEL] ${#VIOLATIONS[@]} controller(s) missing @PreAuthorize:"
for v in "${VIOLATIONS[@]}"; do
  # Extract @RequestMapping path for context
  path=$(grep "@RequestMapping" "$v" 2>/dev/null | head -1 | grep -o '"[^"]*"' | head -1 || echo "(unknown path)")
  echo "  - $(basename "$v") $path"
done

echo ""
echo "Action required:"
echo "  1. Add @PreAuthorize to each listed controller, OR"
echo "  2. Add the controller to WHITELIST in scripts/ci-preauth-check.sh if intentionally public"
echo "     (also verify the path has a matching .permitAll() rule in SecurityConfig.java)"
echo ""

if $FAIL_MODE; then
  echo "[FAIL] Hard-fail mode: exiting 1"
  exit 1
else
  echo "[WARN] Warning mode: exiting 0 (run with --fail to make this block CI)"
  exit 0
fi
