#!/bin/bash
# coherence-check.sh -- one-shot doc-code coherence audit
# Created: 2026-05-30 by @protocoler M3
# Usage: bash scripts/coherence-check.sh [--quiet]
# Output: stdout report in criollo. Exit 0 = no drift, 1 = drift detected.

set -e
QUIET=${1:-}
ROOT=$(git rev-parse --show-toplevel 2>/dev/null || pwd)
cd "$ROOT"

ECHO() { [ "$QUIET" != "--quiet" ] && echo "$@"; }
DRIFT_COUNT=0

ECHO "=== Coherence Audit ($(date +%Y-%m-%d)) ==="
ECHO ""

# Check 1: STATE.md DONE claims vs git log last 20 commits
ECHO "## Check 1: STATE.md DONE vs git log"
RECENT_COMMITS=$(git log --oneline -20 --since="14 days ago" 2>/dev/null | awk '{print $1}')
STATE_RECENT=$(grep -i "^- \*\*v0\.\|DONE.*2026-0[5-6]" .planning/STATE.md 2>/dev/null | head -5 || true)
if [ -z "$STATE_RECENT" ]; then
  ECHO "  (no recent DONE claims found in STATE.md head -- OK)"
else
  ECHO "  Recent DONE claims sampled: $(echo "$STATE_RECENT" | wc -l) entries"
  ECHO "  Recent commits in last 14 days: $(echo "$RECENT_COMMITS" | wc -l)"
fi
ECHO ""

# Check 2: AGENT_TRACKER Active entries vs fs mtime
ECHO "## Check 2: AGENT_TRACKER Active vs filesystem"
if [ -f .planning/AGENT_TRACKER.md ]; then
  ACTIVE_OUTPUTS=$(grep -oE "\.planning/[A-Z_0-9-]+\.md" .planning/AGENT_TRACKER.md 2>/dev/null | sort -u | head -20)
  MISSING=0
  for f in $ACTIVE_OUTPUTS; do
    if [ ! -f "$f" ]; then
      ECHO "  MISSING: $f referenced in AGENT_TRACKER but file does not exist"
      MISSING=$((MISSING+1))
      DRIFT_COUNT=$((DRIFT_COUNT+1))
    elif [ ! -s "$f" ]; then
      ECHO "  EMPTY: $f exists but is 0 bytes"
      MISSING=$((MISSING+1))
      DRIFT_COUNT=$((DRIFT_COUNT+1))
    fi
  done
  ECHO "  Missing/empty outputs: $MISSING"
else
  ECHO "  AGENT_TRACKER.md not found -- skip"
fi
ECHO ""

# Check 3: program-flows linter
ECHO "## Check 3: program-flows linter"
if [ -f scripts/validate-flows.js ]; then
  if command -v node >/dev/null 2>&1; then
    LINTER_OUT=$(node scripts/validate-flows.js 2>&1 | tail -5)
    ECHO "$LINTER_OUT" | sed 's/^/  /'
    ERRORS=$(echo "$LINTER_OUT" | grep -oE "[0-9]+ errors" | head -1 | awk '{print $1}')
    if [ -n "$ERRORS" ] && [ "$ERRORS" -gt 0 ]; then
      DRIFT_COUNT=$((DRIFT_COUNT+ERRORS))
    fi
  else
    ECHO "  node not available -- skip linter"
  fi
else
  ECHO "  scripts/validate-flows.js not found -- skip"
fi
ECHO ""

# Check 4: TAREAS_CEO last-updated freshness
ECHO "## Check 4: TAREAS_CEO.md freshness"
if [ -f .planning/TAREAS_CEO.md ]; then
  MTIME=$(stat -c %Y .planning/TAREAS_CEO.md 2>/dev/null || stat -f %m .planning/TAREAS_CEO.md 2>/dev/null || echo 0)
  if [ "$MTIME" -gt 0 ]; then
    MTIME_DAYS=$(( ($(date +%s) - MTIME) / 86400 ))
    if [ "$MTIME_DAYS" -gt 14 ]; then
      ECHO "  STALE: TAREAS_CEO.md last modified $MTIME_DAYS days ago (>14 threshold)"
      DRIFT_COUNT=$((DRIFT_COUNT+1))
    else
      ECHO "  Fresh: $MTIME_DAYS days since last modification"
    fi
  fi
fi
ECHO ""

ECHO "=== Summary ==="
if [ "$DRIFT_COUNT" -eq 0 ]; then
  ECHO "PASS -- no drift detected"
  exit 0
else
  ECHO "DRIFT DETECTED -- $DRIFT_COUNT issues. Review above."
  exit 1
fi
