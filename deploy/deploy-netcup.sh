#!/usr/bin/env bash
set -Eeuo pipefail

COMPOSE_FILE="${COMPOSE_FILE:-deploy/compose/netcup.yml}"
EDGE_COMPOSE_FILE="${EDGE_COMPOSE_FILE:-deploy/compose/edge.yml}"
COMPOSE_ENV_FILE="${COMPOSE_ENV_FILE:-deploy/netcup.env.example}"
EDGE_ENV_FILE="${EDGE_ENV_FILE:-deploy/edge.env.example}"
EDGE_ENV_VALIDATOR="${EDGE_ENV_VALIDATOR:-scripts/validate-edge-env.sh}"
TOWNPET_ENV_VALIDATOR="${TOWNPET_ENV_VALIDATOR:-scripts/validate-portfolio-env.sh}"
RUNTIME_ROLE_GRANTER="${RUNTIME_ROLE_GRANTER:-deploy/grant-runtime-db-role.sh}"
DEPLOY_LOCK_FILE="${DEPLOY_LOCK_FILE:-/tmp/portfolio-deploy.lock}"
SMOKE_URL="${SMOKE_URL:-}"
DEPLOYMENT_ID="${DEPLOYMENT_ID:-$(date -u +%Y%m%dT%H%M%SZ)-${TOWNPET_BUILD_VERSION:-unknown}}"
PREFLIGHT_ONLY="${PREFLIGHT_ONLY:-0}"
MAX_ATTEMPTS="${MAX_ATTEMPTS:-30}"
SLEEP_SECONDS="${SLEEP_SECONDS:-5}"
PHASE_TIMEOUT_SECONDS="${PHASE_TIMEOUT_SECONDS:-180}"
PULL_TIMEOUT_SECONDS="${PULL_TIMEOUT_SECONDS:-300}"
BACKUP_BEFORE_DEPLOY="${BACKUP_BEFORE_DEPLOY:-0}"
BACKUP_SCRIPT="${BACKUP_SCRIPT:-deploy/backup-portfolio.sh}"
BACKUP_DIR="${BACKUP_DIR:-/opt/backups}"

compose() {
  docker compose --env-file "$COMPOSE_ENV_FILE" -f "$COMPOSE_FILE" "$@"
}

edge_compose() {
  docker compose --env-file "$EDGE_ENV_FILE" -f "$EDGE_COMPOSE_FILE" "$@"
}

run_bounded() {
  timeout_seconds="$1"
  shift
  if command -v timeout >/dev/null 2>&1; then
    timeout --signal=TERM --kill-after=10s "${timeout_seconds}s" "$@"
  else
    echo "warning: timeout command is unavailable; phase is not hard-bounded" >&2
    "$@"
  fi
}

compose_bounded() {
  run_bounded "$PHASE_TIMEOUT_SECONDS" docker compose --env-file "$COMPOSE_ENV_FILE" -f "$COMPOSE_FILE" "$@"
}

edge_compose_bounded() {
  run_bounded "$PHASE_TIMEOUT_SECONDS" docker compose --env-file "$EDGE_ENV_FILE" -f "$EDGE_COMPOSE_FILE" "$@"
}

schema_version() {
  compose exec -T postgres sh -c \
    'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Atqc "SELECT version FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 1"' \
    2>/dev/null | tr -d '\r' || true
}

phase="preflight"
phase_started_epoch="$(date +%s)"
set_phase() {
  phase="$1"
  phase_started_epoch="$(date +%s)"
}
log_event() {
  now_epoch="$(date +%s)"
  duration_seconds="$((now_epoch - phase_started_epoch))"
  echo "event=deployment deployment_id=$DEPLOYMENT_ID phase=$phase outcome=$1 duration_seconds=$duration_seconds${2:+ $2}"
}

diagnostics() {
  set_phase "diagnostics"
  log_event "started"
  compose ps >&2 || true
  edge_compose ps >&2 || true
  for container in townpet-backend townpet-postgres townpet-minio townpet-minio-init townpet-web; do
    docker inspect --format "event=container_state deployment_id=$DEPLOYMENT_ID container={{.Name}} status={{.State.Status}} health={{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}} restart_count={{.RestartCount}} oom_killed={{.State.OOMKilled}}" "$container" >&2 2>/dev/null || true
    docker inspect --format "event=health_log deployment_id=$DEPLOYMENT_ID container={{.Name}} health_log={{json .State.Health.Log}}" "$container" >&2 2>/dev/null || true
  done
  compose logs --tail=200 postgres minio minio-init backend web >&2 || true
  edge_compose logs --tail=100 edge >&2 || true
}

on_exit() {
  status="$?"
  if [[ "$status" -ne 0 ]]; then
    log_event "failed" "exit_code=$status"
    diagnostics
  fi
  exit "$status"
}
trap on_exit EXIT

[[ -f "$COMPOSE_FILE" && -f "$EDGE_COMPOSE_FILE" && -f "$COMPOSE_ENV_FILE" && -f "$EDGE_ENV_FILE" ]] || {
  echo "TownPet netcup deployment asset is missing" >&2
  exit 1
}
[[ -x "$EDGE_ENV_VALIDATOR" && -x "$TOWNPET_ENV_VALIDATOR" && -x "$RUNTIME_ROLE_GRANTER" ]] || {
  echo "deployment env validator is missing or not executable" >&2
  exit 1
}
if command -v flock >/dev/null; then
  exec 9>"$DEPLOY_LOCK_FILE"
  flock -n 9 || { echo "another portfolio deployment is already running" >&2; exit 1; }
elif [[ "${ALLOW_UNSERIALIZED_DEPLOY:-0}" == "1" ]]; then
  echo "warning: flock is unavailable; deployment is explicitly running without a lock" >&2
else
  echo "flock is required for deployment serialization (or set ALLOW_UNSERIALIZED_DEPLOY=1 for local rehearsal)" >&2
  exit 1
fi
"$EDGE_ENV_VALIDATOR" "$EDGE_ENV_FILE"
"$TOWNPET_ENV_VALIDATOR" "$COMPOSE_ENV_FILE"
log_event "success"
docker network inspect edge >/dev/null 2>&1 || docker network create edge >/dev/null
compose config >/dev/null
docker compose --env-file "$EDGE_ENV_FILE" -f "$EDGE_COMPOSE_FILE" config >/dev/null

if [[ "$PREFLIGHT_ONLY" == "1" ]]; then
  log_event "success" "preflight_only=true"
  exit 0
fi

if [[ "$BACKUP_BEFORE_DEPLOY" == "1" ]]; then
  [[ -x "$BACKUP_SCRIPT" ]] || { echo "backup script is missing or not executable: $BACKUP_SCRIPT" >&2; exit 1; }
  set_phase "backup"
  # Subshell: the sourced file also names images and a build version, which must
  # not replace the promoted ones passed to this script.
  (
    set -a
    # The validated secret env file supplies the database and MinIO credentials
    # to the backup subprocess; values are never printed by this script.
    source "$COMPOSE_ENV_FILE"
    set +a
    POSTGRES_CONTAINER=townpet-postgres \
    MINIO_CONTAINER=townpet-minio \
    BACKEND_CONTAINER=townpet-backend \
    POSTGRES_USER="$POSTGRES_USER" \
    POSTGRES_DB="$POSTGRES_DB" \
    MINIO_ACCESS_KEY="$TOWNPET_MINIO_ACCESS_KEY" \
    MINIO_SECRET_KEY="$TOWNPET_MINIO_SECRET_KEY" \
    MINIO_BUCKET="$TOWNPET_MINIO_BUCKET" \
    MINIO_PRESIGN_EXPIRY_SECONDS="$TOWNPET_MINIO_PRESIGN_EXPIRY_SECONDS" \
    BACKUP_DIR="$BACKUP_DIR" \
    BACKUP_EXECUTION_ID="$DEPLOYMENT_ID" \
    "$BACKUP_SCRIPT"
  )
  log_event "success" "paired_backup=true"
fi

previous_image="$(docker inspect --format '{{.Config.Image}}' townpet-backend 2>/dev/null || true)"
previous_web_image="$(docker inspect --format '{{.Config.Image}}' townpet-web 2>/dev/null || true)"
# Every image is here before the first container is replaced, so a failed download stops nothing.
# Those of the photo storage can no longer be downloaded, so only missing ones are fetched.
set_phase "pull"
run_bounded "$PULL_TIMEOUT_SECONDS" docker compose --env-file "$EDGE_ENV_FILE" -f "$EDGE_COMPOSE_FILE" pull --policy missing
run_bounded "$PULL_TIMEOUT_SECONDS" docker compose --env-file "$COMPOSE_ENV_FILE" -f "$COMPOSE_FILE" pull --policy missing
log_event "success"
set_phase "edge"
edge_compose_bounded up -d
log_event "success"
set_phase "postgres"
# A recreated database refuses connections for a few seconds, and the next step connects.
compose_bounded up -d --wait postgres
log_event "success"
set_phase "runtime_role"
COMPOSE_FILE="$COMPOSE_FILE" COMPOSE_ENV_FILE="$COMPOSE_ENV_FILE" "$RUNTIME_ROLE_GRANTER"
log_event "success"
set_phase "migration_guard"
schema_before="$(schema_version)"
if [[ -z "$schema_before" ]]; then
  log_event "failed" "reason=unable_to_read_flyway_version"
  exit 1
fi
log_event "success" "schema_version_present=true"
set_phase "application"
attempts="$MAX_ATTEMPTS"
# up fails when the backend never becomes healthy. web is then not started, so
# there is nothing to wait for: go straight to diagnostics and rollback.
if compose_bounded up -d minio minio-init backend web; then
  log_event "success"
else
  log_event "failed" "reason=compose_up_failed"
  attempts=0
fi

ready=1
set_phase "web_local_readiness"
for _ in $(seq 1 "$attempts"); do
  backend_health="$(docker inspect --format '{{.State.Health.Status}}' townpet-backend 2>/dev/null || true)"
  web_health="$(docker inspect --format '{{.State.Health.Status}}' townpet-web 2>/dev/null || true)"
  web_status="$(docker inspect --format '{{.State.Status}}' townpet-web 2>/dev/null || true)"
  web_local_http=0
  if docker exec townpet-web wget -qO- http://127.0.0.1/index.html >/dev/null 2>&1; then
    web_local_http=1
  fi
  if [[ "$backend_health" == "healthy" && "$web_status" == "running" ]] && \
    [[ "$web_local_http" == "1" ]]; then
    ready=0
    log_event "success" "backend_health=$backend_health web_health=$web_health web_readiness=local_http"
    break
  fi
  sleep "$SLEEP_SECONDS"
done

if [[ "$ready" -ne 0 ]]; then
  log_event "failed" "reason=readiness_timeout backend_health=${backend_health:-unknown} web_health=${web_health:-unknown} web_status=${web_status:-unknown} web_local_http=${web_local_http:-unknown} attempts=$attempts"
  # Preserve the failed image's state and logs before rollback replaces the
  # container. Otherwise a restart loop is indistinguishable from a healthy
  # rollback container in the final diagnostics.
  diagnostics
fi

if [[ "$ready" -eq 0 ]]; then
  set_phase "edge_refresh"
  # The edge stack is a separate Compose project. Recreating web changes its
  # container IP, so force-recreate Caddy only after local web HTTP is ready.
  edge_compose_bounded up -d --force-recreate edge
  log_event "success" "upstream_dns_refreshed=true"
fi

if [[ "$ready" -eq 0 && -n "$SMOKE_URL" ]]; then
  set_phase "smoke"
  curl --fail --silent --show-error --location --max-time 10 "$SMOKE_URL" >/dev/null || ready=1
  [[ "$ready" -eq 0 ]] && log_event "success" "smoke_url_configured=true"
fi

if [[ "$ready" -eq 0 ]]; then
  set_phase "complete"
  log_event "success"
  exit 0
fi

schema_after="$(schema_version)"
if [[ -z "$schema_after" || "$schema_before" != "$schema_after" ]]; then
  set_phase "rollback"
  log_event "unavailable" "reason=schema_changed_or_unreadable automatic_image_rollback=false"
  diagnostics
  exit 1
fi

set_phase "rollback"
echo "event=deployment deployment_id=$DEPLOYMENT_ID phase=rollback outcome=started" >&2
if [[ -z "$previous_image" ]]; then
  echo "event=deployment deployment_id=$DEPLOYMENT_ID phase=rollback outcome=unavailable reason=no_previous_backend_image" >&2
  exit 1
fi
if [[ -n "$previous_web_image" ]]; then
  TOWNPET_BACKEND_IMAGE="$previous_image" TOWNPET_WEB_IMAGE="$previous_web_image" compose_bounded up -d backend web
else
  TOWNPET_BACKEND_IMAGE="$previous_image" compose_bounded up -d backend web
fi
for _ in $(seq 1 "$MAX_ATTEMPTS"); do
  backend_health="$(docker inspect --format '{{.State.Health.Status}}' townpet-backend 2>/dev/null || true)"
  web_health="$(docker inspect --format '{{.State.Health.Status}}' townpet-web 2>/dev/null || true)"
  [[ "$backend_health" == "healthy" && "$web_health" == "healthy" ]] && {
    if [[ -n "$SMOKE_URL" ]] && ! curl --fail --silent --show-error --location --max-time 10 "$SMOKE_URL" >/dev/null; then
      echo "event=deployment deployment_id=$DEPLOYMENT_ID phase=rollback outcome=smoke_failed" >&2
      exit 1
    fi
    echo "event=deployment deployment_id=$DEPLOYMENT_ID phase=rollback outcome=success backend_image=$previous_image" >&2
    exit 1
  }
  sleep "$SLEEP_SECONDS"
done
log_event "failed" "reason=rollback_readiness_timeout backend_health=${backend_health:-unknown} web_health=${web_health:-unknown} attempts=$MAX_ATTEMPTS"
compose ps >&2 || true
compose logs --tail=200 backend >&2 || true
echo "rollback failed" >&2
exit 1
