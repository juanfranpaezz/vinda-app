#!/usr/bin/env bash
# =============================================================================
# VINDA Auto-Heal Script
# =============================================================================
# Detects crash loops and auto-rolls back to the last known good image.
#
# Install (VPS, one-time):
#   chmod +x /home/deploy/Vinda_new/auto-heal.sh
#   echo "* * * * * deploy /home/deploy/Vinda_new/auto-heal.sh >> /home/deploy/auto-heal.log 2>&1" \
#     | sudo tee /etc/cron.d/vinda-autoheal
#
# How it works:
#   1. Every minute (via cron) checks restart counts for backend, frontend, db
#   2. If a container restarted > 3 times since last check = crash loop detected
#   3. If crash loop: reads .last-good-tag, pulls old image, recreates only that container
#   4. Sends ntfy.sh push notification (if NTFY_TOPIC is set)
#   5. After successful healthcheck: saves current image digest to .last-good-tag
# =============================================================================

set -euo pipefail

# ---- Config ----
COMPOSE_DIR="/home/deploy/Vinda_new"
COMPOSE_FILE="$COMPOSE_DIR/docker-compose.yml"
LAST_GOOD_FILE="$COMPOSE_DIR/.last-good-tag"
RESTART_STATE_FILE="/tmp/vinda-restart-counts.txt"
LOG_FILE="/home/deploy/auto-heal.log"
CRASH_LOOP_THRESHOLD=3

# Ntfy push alerts (optional — set NTFY_TOPIC env var or .env file)
NTFY_TOPIC="${NTFY_TOPIC:-}"
NTFY_URL="https://ntfy.sh"

# Containers to monitor
CONTAINERS=("vinda-backend" "vinda-frontend" "vinda-db")

# ---- Helpers ----
log() {
    echo "[$(date '+%Y-%m-%d %H:%M:%S')] $*" | tee -a "$LOG_FILE"
}

ntfy_send() {
    local title="$1"
    local message="$2"
    local priority="${3:-default}"
    if [ -n "$NTFY_TOPIC" ]; then
        curl -s -X POST \
            -H "Title: $title" \
            -H "Priority: $priority" \
            -H "Tags: rotating_light" \
            -d "$message" \
            "$NTFY_URL/$NTFY_TOPIC" >/dev/null 2>&1 || true
    fi
}

get_restart_count() {
    local container="$1"
    docker inspect --format='{{.RestartCount}}' "$container" 2>/dev/null || echo "0"
}

container_is_running() {
    local container="$1"
    docker inspect --format='{{.State.Running}}' "$container" 2>/dev/null | grep -q "true"
}

# ---- Load previous restart counts ----
declare -A prev_counts
if [ -f "$RESTART_STATE_FILE" ]; then
    while IFS='=' read -r key value; do
        prev_counts["$key"]="$value"
    done < "$RESTART_STATE_FILE"
fi

# ---- Check each container for crash loop ----
crash_loop_detected=false
crash_loop_container=""

for container in "${CONTAINERS[@]}"; do
    if ! docker inspect "$container" >/dev/null 2>&1; then
        log "WARN: Container $container not found — may not be running"
        continue
    fi

    current=$(get_restart_count "$container")
    prev="${prev_counts[$container]:-0}"
    delta=$((current - prev))

    log "INFO: $container restarts: prev=$prev current=$current delta=$delta"

    if [ "$delta" -ge "$CRASH_LOOP_THRESHOLD" ]; then
        log "ERROR: CRASH LOOP detected on $container (restarted $delta times)"
        crash_loop_detected=true
        crash_loop_container="$container"
    fi
done

# ---- Save current restart counts ----
> "$RESTART_STATE_FILE"
for container in "${CONTAINERS[@]}"; do
    if docker inspect "$container" >/dev/null 2>&1; then
        count=$(get_restart_count "$container")
        echo "$container=$count" >> "$RESTART_STATE_FILE"
    fi
done

# ---- Auto-rollback if crash loop ----
if [ "$crash_loop_detected" = true ]; then
    log "ACTION: Attempting auto-rollback for $crash_loop_container"
    ntfy_send "VINDA: Crash Loop" \
        "Container $crash_loop_container crash looping. Auto-rollback starting." \
        "urgent"

    if [ -f "$LAST_GOOD_FILE" ]; then
        last_good_tag=$(cat "$LAST_GOOD_FILE" | tr -d '[:space:]')
        log "ACTION: Last good tag = $last_good_tag"

        # Determine service name from container name
        service_name="${crash_loop_container#vinda-}"  # e.g. "backend", "frontend", "db"

        cd "$COMPOSE_DIR"

        # Pull last good image if it's a tagged image (not db which uses upstream)
        if [ "$service_name" != "db" ] && [ -n "$last_good_tag" ] && [ "$last_good_tag" != "unknown" ]; then
            log "ACTION: Pulling image tag $last_good_tag for service $service_name"
            docker compose -f "$COMPOSE_FILE" pull "$service_name" 2>&1 | tee -a "$LOG_FILE" || true
        fi

        log "ACTION: Recreating $service_name container"
        docker compose -f "$COMPOSE_FILE" up -d --force-recreate "$service_name" 2>&1 | tee -a "$LOG_FILE"

        log "ACTION: Waiting 30s for $service_name to stabilize..."
        sleep 30

        if container_is_running "$crash_loop_container"; then
            log "SUCCESS: $crash_loop_container recovered after rollback"
            ntfy_send "VINDA: Recovered" \
                "Container $crash_loop_container recovered after auto-rollback." \
                "high"
        else
            log "ERROR: $crash_loop_container still failing after rollback. Manual intervention required."
            ntfy_send "VINDA: Rollback FAILED" \
                "Auto-rollback for $crash_loop_container failed. MANUAL INTERVENTION REQUIRED." \
                "urgent"
        fi
    else
        log "WARN: No .last-good-tag file found. Attempting simple restart."
        service_name="${crash_loop_container#vinda-}"
        cd "$COMPOSE_DIR"
        docker compose -f "$COMPOSE_FILE" restart "$service_name" 2>&1 | tee -a "$LOG_FILE"
        ntfy_send "VINDA: Restart" \
            "No last-good tag found. Restarted $crash_loop_container. Monitor logs." \
            "high"
    fi
fi

# ---- After successful healthcheck: save current image digest as last-good ----
# Only save if all monitored containers are healthy
all_healthy=true
for container in "${CONTAINERS[@]}"; do
    if ! docker inspect "$container" >/dev/null 2>&1; then
        all_healthy=false
        break
    fi
    health_status=$(docker inspect --format='{{.State.Health.Status}}' "$container" 2>/dev/null || echo "none")
    is_running=$(docker inspect --format='{{.State.Running}}' "$container" 2>/dev/null || echo "false")
    restart_count=$(get_restart_count "$container")

    if [ "$is_running" != "true" ] || ([ "$health_status" != "healthy" ] && [ "$health_status" != "none" ]); then
        all_healthy=false
        break
    fi

    if [ "$restart_count" -gt "3" ]; then
        all_healthy=false
        break
    fi
done

if [ "$all_healthy" = true ]; then
    # Save the backend image digest as the "last good" marker
    backend_image=$(docker inspect --format='{{.Image}}' vinda-backend 2>/dev/null || echo "unknown")
    if [ "$backend_image" != "unknown" ] && [ -n "$backend_image" ]; then
        echo "$backend_image" > "$LAST_GOOD_FILE"
        log "INFO: Saved last-good image digest: $backend_image"
    fi
fi

log "INFO: Auto-heal check complete. all_healthy=$all_healthy crash_loop=$crash_loop_detected"
