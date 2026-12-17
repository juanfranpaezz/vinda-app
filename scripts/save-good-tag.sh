#!/usr/bin/env bash
# =============================================================================
# Save Last-Good Image Tag
# =============================================================================
# Called by deploy.sh after a successful deploy + healthcheck.
# Saves the current backend image digest so auto-heal.sh can roll back to it.
#
# Usage: bash scripts/save-good-tag.sh
# =============================================================================

COMPOSE_DIR="/home/deploy/Vinda_new"
LAST_GOOD_FILE="$COMPOSE_DIR/.last-good-tag"
LOG_FILE="/home/deploy/auto-heal.log"

log() {
    echo "[$(date '+%Y-%m-%d %H:%M:%S')] [save-good-tag] $*" | tee -a "$LOG_FILE"
}

# Wait for backend to be healthy (max 3 min)
log "Waiting for vinda-backend to be healthy..."
for i in $(seq 1 36); do
    health=$(docker inspect --format='{{.State.Health.Status}}' vinda-backend 2>/dev/null || echo "unknown")
    if [ "$health" = "healthy" ]; then
        log "Backend is healthy after $((i * 5))s"
        break
    fi
    sleep 5
done

# Get and save the backend image digest
backend_image=$(docker inspect --format='{{.Image}}' vinda-backend 2>/dev/null || echo "")
if [ -n "$backend_image" ] && [ "$backend_image" != "" ]; then
    echo "$backend_image" > "$LAST_GOOD_FILE"
    log "Saved last-good image digest: $backend_image"
else
    log "WARN: Could not retrieve backend image digest — .last-good-tag not updated"
fi
